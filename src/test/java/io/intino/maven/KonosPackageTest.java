package io.intino.maven;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.assertEquals;

class KonosPackageTest {
    @TempDir Path directory;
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
