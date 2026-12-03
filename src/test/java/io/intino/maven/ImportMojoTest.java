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
			org.junit.jupiter.api.Assertions.assertEquals("true", model.getProperties().getProperty("intino.migrated"));
			var goals = model.getBuild().getPlugins().get(0).getExecutions().stream().flatMap(e -> e.getGoals().stream()).toList();
			org.junit.jupiter.api.Assertions.assertFalse(goals.contains("import"));
			org.junit.jupiter.api.Assertions.assertTrue(goals.containsAll(java.util.List.of("export", "generate", "package-ui")));
		}
		assertThrows(MojoExecutionException.class, mojo::execute);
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

	@Test void stillRequiresConverterConfigurationForServer() {
		assertThrows(MojoExecutionException.class, new ImportMojo()::execute);
	}
}
