package io.intino.maven;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.assertEquals;

class KonosPackageTest {
    @TempDir Path directory;
	@Test void generationWithoutKonosDoesNotResolveOrRunBuilder() throws Exception {
		var mojo = new CompileMojo();
		set(mojo, "projectDirectory", directory.toFile());
		for (String mode : java.util.List.of("Build", "OnlyElements", "Export"))
			org.junit.jupiter.api.Assertions.assertNull(mojo.execute(mode));
		org.junit.jupiter.api.Assertions.assertFalse(Files.exists(directory.resolve("target")));
	}
	@Test void releasingAccessorsWithoutKonosDoesNotRequireDistributionManagement() throws Exception {
		var mojo = new ExportMojo();
		set(mojo, "projectDirectory", directory.toFile());
		var model = new org.apache.maven.model.Model(); model.setPackaging("jar");
		var session = new org.apache.maven.execution.MavenSession(null, null,
			new org.apache.maven.execution.DefaultMavenExecutionRequest(), new org.apache.maven.execution.DefaultMavenExecutionResult());
		session.setProjects(java.util.List.of(new org.apache.maven.project.MavenProject(model)));
		var field = ExportMojo.class.getDeclaredField("session"); field.setAccessible(true); field.set(mojo, session);
		org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> mojo.exportAccessors(true));
	}
	@Test void incrementalGoalInvokesBuilderOnlyForChangedOrForcedInputs() throws Exception {
		Path source = Files.createDirectories(directory.resolve("src"));
		Path model = source.resolve("Model.tara"); Files.writeString(model, "model v1");
		Path gen = Files.createDirectories(directory.resolve("gen"));
		Path arguments = directory.resolve("build.args"); Files.writeString(arguments, model + "#true\n\noutputpath\n" + gen + "\n");
		Path fake = directory.resolve("FakeBuilder.java");
		Files.writeString(fake, """
			public class FakeBuilder {
			  public static void main(String[] args) throws Exception {
			    var lines = java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]));
			    var gen = java.nio.file.Path.of(lines.get(lines.indexOf("outputpath") + 1));
			    java.nio.file.Files.writeString(gen.resolve("Main.java"), "class Main {}");
			    java.nio.file.Files.writeString(gen.resolve("runs.txt"), "run\\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			  }
			}
			""");
		assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, fake.toString()));
		Path builder = directory.resolve("builder.jar");
		var manifest = new java.util.jar.Manifest(); manifest.getMainAttributes().putValue("Manifest-Version", "1.0"); manifest.getMainAttributes().putValue("Main-Class", "FakeBuilder");
		try (var jar = new java.util.jar.JarOutputStream(Files.newOutputStream(builder), manifest)) {
			jar.putNextEntry(new java.util.jar.JarEntry("FakeBuilder.class")); jar.write(Files.readAllBytes(directory.resolve("FakeBuilder.class"))); jar.closeEntry();
		}
		var mojo = new CompileMojo();
		set(mojo, "projectDirectory", directory.toFile()); set(mojo, "sourceDirectory", source.toFile());
		set(mojo, "buildDirectory", directory.resolve("target").toFile()); set(mojo, "outputDirectory", directory.resolve("classes").toFile());
		set(mojo, "incremental", true);
		set(mojo, "project", new org.apache.maven.project.MavenProject(new org.apache.maven.model.Model()));
		var method = KonosMojo.class.getDeclaredMethod("generateIncrementally", String.class, Path.class, Path.class); method.setAccessible(true);
		method.invoke(mojo, "Build", builder, arguments);
		var time = Files.getLastModifiedTime(gen.resolve("Main.java"));
		method.invoke(mojo, "Build", builder, arguments);
		assertEquals(1, Files.readAllLines(gen.resolve("runs.txt")).size());
		Files.writeString(model, "model v2"); method.invoke(mojo, "Build", builder, arguments);
		assertEquals(2, Files.readAllLines(gen.resolve("runs.txt")).size());
		assertEquals(time, Files.getLastModifiedTime(gen.resolve("Main.java")));
		set(mojo, "forceGeneration", true); method.invoke(mojo, "Build", builder, arguments);
		assertEquals(3, Files.readAllLines(gen.resolve("runs.txt")).size());
	}
    @Test void qualifiedGenerationPackageIsUsedWithoutAppendingItToTheUiDirectory() throws Exception {
        var mojo = new CompileMojo();
        set(mojo, "generationPackage", "io.quassar.site.box");
        assertEquals("io.quassar.site.box", generationPackage(mojo));
    }
    @Test void suffixStillUsesTheUiDirectoryAsItsBasePackage() throws Exception {
        var source = directory.resolve("src");
        Files.createDirectories(source.resolve("io/example"));
        Files.writeString(source.resolve("io/example/UI.tara"), "dsl Konos");
        var mojo = new CompileMojo();
        set(mojo, "generationPackage", "box");set(mojo, "sourceDirectory", source.toFile());
        assertEquals("io.example.box", generationPackage(mojo));
    }
    @Test void generatedArgumentsKeepProjectNamePathsPhaseAndArchetypeSeparate() throws Exception {
        var root = directory.resolve("workspace");var module = root.resolve("server");
        Files.createDirectories(root.resolve(".mvn"));Files.createDirectories(module.resolve("src"));
        Files.writeString(module.resolve("src/UI.tara"),"dsl Konos");
        var mojo = new CompileMojo();
        set(mojo,"projectDirectory",module.toFile());set(mojo,"buildDirectory",module.resolve("target").toFile());
        set(mojo,"sourceDirectory",module.resolve("src").toFile());set(mojo,"generatedSourcesDirectory",module.resolve("gen").toFile());
        set(mojo,"outputDirectory",module.resolve("classes").toFile());set(mojo,"groupId","io.example");set(mojo,"artifactId","server");set(mojo,"version","1.0.0");
        set(mojo,"generationPackage","io.example.box");set(mojo,"archetype","io.example:base:1.0.0");
        var repository=(org.apache.maven.artifact.repository.ArtifactRepository)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class[]{org.apache.maven.artifact.repository.ArtifactRepository.class},(proxy,method,args)->method.getName().equals("getBasedir") ? directory.toString() : null);
        set(mojo,"localRepository",repository);
        var method=KonosMojo.class.getDeclaredMethod("createArgumentsFile",String.class);method.setAccessible(true);
        var lines=Files.readAllLines((Path)method.invoke(mojo,"Export"));
        assertEquals("workspace",lines.get(lines.indexOf("project")+1));
        assertEquals(root.toString(),lines.get(lines.indexOf("project.path")+1));
        assertEquals("COMPILE",lines.get(lines.indexOf("phase")+1));
        assertEquals("io.example:base:1.0.0",lines.get(lines.indexOf("archetype")+1));
		assertEquals(module.resolve("target/intino/accessors").toString(), lines.get(lines.indexOf("outputpath")+1));
		var buildLines = Files.readAllLines((Path)method.invoke(mojo,"Build"));
		assertEquals(module.resolve("gen").toString(), buildLines.get(buildLines.indexOf("outputpath")+1));
		set(mojo,"accessorsDirectory",module.resolve("custom-accessors").toFile());
		var customLines = Files.readAllLines((Path)method.invoke(mojo,"Export"));
		assertEquals(module.resolve("custom-accessors").toString(), customLines.get(customLines.indexOf("outputpath")+1));
    }

    @Test void pomOnlyBuildUsesItsConfiguredVersionEvenWhenLegioIsPresent() throws Exception {
        Files.writeString(directory.resolve("artifact.legio"),"Dsl(name=\"Konos\", version=\"14.2.2\")");
        var mojo = new CompileMojo();set(mojo,"projectDirectory",directory.toFile());
        set(mojo,"intinoBuilderVersion","14.3.9");
        var method=KonosMojo.class.getDeclaredMethod("currentBuilderVersion");method.setAccessible(true);
        assertEquals("14.3.9",method.invoke(mojo));
        set(mojo,"useLegioSettings",true);assertEquals("14.2.2",method.invoke(mojo));
    }

    private static void set(Object mojo, String name, Object value) throws Exception {
        var field = KonosMojo.class.getDeclaredField(name);field.setAccessible(true);field.set(mojo,value);
    }
    private static Object generationPackage(Object mojo) throws Exception {
        var method = KonosMojo.class.getDeclaredMethod("generationPackage");method.setAccessible(true);return method.invoke(mojo);
    }
}
