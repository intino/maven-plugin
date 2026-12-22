package io.intino.maven;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.apache.maven.plugin.MojoExecutionException;

class ImportMojoTest {
	@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory;

	@Test void automaticImportFromOldPomDoesNotModifyAnything() throws Exception {
		var mojo = new ImportMojo();
		var execution = new org.apache.maven.plugin.MojoExecution(new org.apache.maven.model.Plugin(), "import", "legacy");
		execution.setLifecyclePhase("initialize");
		set(mojo, "mojoExecution", execution);
		assertDoesNotThrow(mojo::execute);
	}

	@Test void migrationWritesMavenLifecycleWithoutAutomaticImport() throws Exception {
		var pom = directory.resolve("pom.xml");
		java.nio.file.Files.writeString(pom, "<project><modelVersion>4.0.0</modelVersion><groupId>example</groupId><artifactId>server</artifactId><version>1</version><build><plugins><plugin><groupId>io.intino</groupId><artifactId>intino-maven-plugin</artifactId><executions><execution><goals><goal>import</goal><goal>export</goal><goal>generate</goal></goals></execution></executions></plugin></plugins></build></project>");
		var mojo = new ImportMojo();
		set(mojo, "projectDirectory", directory.toFile()); set(mojo, "intinoMavenVersion", "1.0.0");
		set(mojo, "javaVersion", "21");
		var method = ImportMojo.class.getDeclaredMethod("configureGeneratedPom", java.nio.file.Path.class, String.class);
		method.setAccessible(true); method.invoke(mojo, pom, "Dsl(name=\"Konos\", version=\"14.2.2\")");
		try (var reader = java.nio.file.Files.newBufferedReader(pom)) {
			var model = new org.apache.maven.model.io.xpp3.MavenXpp3Reader().read(reader);
			org.junit.jupiter.api.Assertions.assertNull(model.getProperties().getProperty("intino.migrated"));
			org.junit.jupiter.api.Assertions.assertEquals("out/build/server", model.getBuild().getDirectory());
			org.junit.jupiter.api.Assertions.assertEquals("out/production/server", model.getBuild().getOutputDirectory());
			org.junit.jupiter.api.Assertions.assertEquals("out/test/server", model.getBuild().getTestOutputDirectory());
			var goals = model.getBuild().getPlugins().get(0).getExecutions().stream().flatMap(e -> e.getGoals().stream()).toList();
			org.junit.jupiter.api.Assertions.assertFalse(goals.contains("import"));
			org.junit.jupiter.api.Assertions.assertTrue(goals.containsAll(java.util.List.of("export", "generate", "package-ui")));
		}
		var complete = ImportMojo.class.getDeclaredMethod("markMigrated", java.nio.file.Path.class);
		complete.setAccessible(true); complete.invoke(mojo, pom);
		assertThrows(MojoExecutionException.class, mojo::execute);
	}

	@Test void initializationSkipsMigratedModulesWithoutRequiringLegioOrConverters() throws Exception {
		var pom = directory.resolve("pom.xml");
		String content = "<project><properties><intino.migrated>true</intino.migrated></properties></project>";
		java.nio.file.Files.writeString(pom, content);
		var mojo = new ImportMojo();
		set(mojo, "projectDirectory", directory.toFile());
		set(mojo, "skipMigrated", true);
		assertDoesNotThrow(mojo::execute);
		org.junit.jupiter.api.Assertions.assertEquals(content, java.nio.file.Files.readString(pom));
	}

	@Test void failedImportDoesNotMarkMigrationComplete() throws Exception {
		var pom = directory.resolve("pom.xml");
		String content = "<project><modelVersion>4.0.0</modelVersion></project>";
		java.nio.file.Files.writeString(pom, content);
		java.nio.file.Files.writeString(directory.resolve("artifact.legio"), "Artifact(groupId=\"example\", version=\"1\") server");
		var mojo = new ImportMojo();
		set(mojo, "projectDirectory", directory.toFile());
		set(mojo, "legio2mavenVersion", null);
		set(mojo, "skipMigrated", true);
		var failure = assertThrows(MojoExecutionException.class, mojo::execute);
		org.junit.jupiter.api.Assertions.assertTrue(failure.getMessage().contains("legio2mavenVersion"));
		org.junit.jupiter.api.Assertions.assertEquals(content, java.nio.file.Files.readString(pom));
	}

	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"out", "custom output/classes"})
	void migratedOutputPathsRemainPortableForNestedModules(String output) throws Exception {
		var project = directory.resolve("project.legio");
		java.nio.file.Files.writeString(project, "dsl Legio");
		if (!output.equals("out")) {
			java.nio.file.Files.createDirectories(directory.resolve(".idea"));
			java.nio.file.Files.writeString(directory.resolve(".idea/misc.xml"),
				"<project><component><output url=\"file://$PROJECT_DIR$/" + output + "\" /></component></project>");
		}
		var module = java.nio.file.Files.createDirectories(directory.resolve("apps/site"));
		var pom = module.resolve("pom.xml");
		java.nio.file.Files.writeString(pom, "<project><modelVersion>4.0.0</modelVersion><groupId>example</groupId><artifactId>site</artifactId><version>1</version><build><directory>/old/workspace/build</directory><outputDirectory>/old/workspace/classes</outputDirectory><testOutputDirectory>/old/workspace/tests</testOutputDirectory></build></project>");
		var mojo = new ImportMojo();
		set(mojo, "projectDirectory", directory.toFile());
		set(mojo, "projectFile", project.toFile());
		set(mojo, "intinoMavenVersion", "1.0.0");
		set(mojo, "javaVersion", "21");
		var method = ImportMojo.class.getDeclaredMethod("configureGeneratedPom", java.nio.file.Path.class, String.class);
		method.setAccessible(true);
		method.invoke(mojo, pom, "Dsl(name=\"Konos\", version=\"14.3.9\")");
		try (var reader = java.nio.file.Files.newBufferedReader(pom)) {
			var build = new org.apache.maven.model.io.xpp3.MavenXpp3Reader().read(reader).getBuild();
			org.junit.jupiter.api.Assertions.assertEquals("../../" + output + "/build/site", build.getDirectory());
			org.junit.jupiter.api.Assertions.assertEquals("../../" + output + "/production/site", build.getOutputDirectory());
			org.junit.jupiter.api.Assertions.assertEquals("../../" + output + "/test/site", build.getTestOutputDirectory());
			var relocatedRoot = directory.resolve("relocated/workspace");
			org.junit.jupiter.api.Assertions.assertEquals(relocatedRoot.resolve(output + "/build/site"),
				relocatedRoot.resolve("apps/site").resolve(build.getDirectory()).normalize());
		}
		org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.readString(pom).contains(directory.toString()));
	}

	private static void set(ImportMojo mojo, String name, Object value) throws Exception {
		var field = ImportMojo.class.getDeclaredField(name); field.setAccessible(true); field.set(mojo, value);
	}
	@Test void usesCurrentLegioBuilderInsteadOfOldPomVersion() throws Exception {
		var mojo = new ImportMojo();
		var version = ImportMojo.class.getDeclaredField("intinoBuilderVersion");
		version.setAccessible(true); version.set(mojo, "14.2.1");
		var configuration = ImportMojo.class.getDeclaredMethod("configuration", String.class);
		configuration.setAccessible(true);
		var result = (org.codehaus.plexus.util.xml.Xpp3Dom) configuration.invoke(mojo, "Dsl(name=\"Konos\", version=\"14.2.2\")");
		org.junit.jupiter.api.Assertions.assertEquals("14.2.2", result.getChild("intinoBuilderVersion").getValue());
	}
	@Test void skipsAggregatorWithoutConverterConfiguration() throws Exception {
		var mojo = new ImportMojo();
		var packaging = ImportMojo.class.getDeclaredField("packaging");
		packaging.setAccessible(true);
		packaging.set(mojo, "pom");
		assertDoesNotThrow(mojo::execute);
	}

	@Test void ordinaryMavenModuleIsSkippedWithoutConverterConfiguration() throws Exception {
		var mojo = new ImportMojo();
		set(mojo, "projectDirectory", directory.toFile());
		assertDoesNotThrow(mojo::execute);
	}
	@Test void configurationWithoutKonosDoesNotInventBuilderVersion() throws Exception {
		var mojo = new ImportMojo();
		var method = ImportMojo.class.getDeclaredMethod("configuration", String.class);
		method.setAccessible(true);
		var configuration = (org.codehaus.plexus.util.xml.Xpp3Dom) method.invoke(mojo, "Dsl(name=\"Other\", version=\"1\")");
		org.junit.jupiter.api.Assertions.assertNull(configuration.getChild("intinoBuilderVersion"));
		org.junit.jupiter.api.Assertions.assertEquals("1.2.6", configuration.getChild("legio2mavenVersion").getValue());
		org.junit.jupiter.api.Assertions.assertEquals("1.3.5", configuration.getChild("legio2packagejsonVersion").getValue());
	}
	@Test void legacyPositionalDslAndParametersWithDefaultsAreMigrated() throws Exception {
		var method = ImportMojo.class.getDeclaredMethod("configuration", String.class);
		method.setAccessible(true);
		var configuration = (org.codehaus.plexus.util.xml.Xpp3Dom) method.invoke(new ImportMojo(), "Dsl(\"konos\", \"14.2.2\") > Builder(generationPackage=\"box\")\nParameter(\"port\")\nParameter(\"dsl-group-id-pattern\", \"monet.forge.dsls.%s\")\nParameter(\"dsl-artifact-id-pattern\", \"builder\")");
		org.junit.jupiter.api.Assertions.assertEquals("14.2.2", configuration.getChild("intinoBuilderVersion").getValue());
		org.junit.jupiter.api.Assertions.assertEquals("port;dsl-group-id-pattern;dsl-artifact-id-pattern", configuration.getChild("moduleParameters").getValue());
	}
	@Test void explicitConverterVersionsArePreservedWithoutKonos() throws Exception {
		var mojo = new ImportMojo();
		set(mojo, "legio2mavenVersion", "2.0");
		set(mojo, "legio2packagejsonVersion", "3.0");
		var method = ImportMojo.class.getDeclaredMethod("configuration", String.class);
		method.setAccessible(true);
		var configuration = (org.codehaus.plexus.util.xml.Xpp3Dom) method.invoke(mojo, "Artifact(groupId=\"example\", version=\"1\") builder");
		org.junit.jupiter.api.Assertions.assertEquals("2.0", configuration.getChild("legio2mavenVersion").getValue());
		org.junit.jupiter.api.Assertions.assertEquals("3.0", configuration.getChild("legio2packagejsonVersion").getValue());
	}
}
