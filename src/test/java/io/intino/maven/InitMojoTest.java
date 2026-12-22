package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InitMojoTest {
	@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory;
	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {
		"Artifact(groupId=\"example\", version=\"1\") plain",
		"Artifact(\"example\", \"1\") plain"
	})
	void initializesModuleWithoutKonos(String artifact) throws Exception {
		var module = java.nio.file.Files.createDirectory(directory.resolve("plain"));
		java.nio.file.Files.writeString(module.resolve("artifact.legio"), artifact);
		var mojo = new InitMojo();
		var field = InitMojo.class.getDeclaredField("directory"); field.setAccessible(true); field.set(mojo, directory.toFile());
		var plugin = new org.apache.maven.model.Plugin(); plugin.setVersion("1.0.5");
		field = InitMojo.class.getDeclaredField("mojoExecution"); field.setAccessible(true);
		field.set(mojo, new org.apache.maven.plugin.MojoExecution(plugin, "init", "test"));
		mojo.execute();
		org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.isRegularFile(directory.resolve("pom.xml")));
		var content = java.nio.file.Files.readString(module.resolve("pom.xml"));
		org.junit.jupiter.api.Assertions.assertFalse(content.contains("intinoBuilderVersion"));
		try (var reader = java.nio.file.Files.newBufferedReader(module.resolve("pom.xml"))) {
			var model = new org.apache.maven.model.io.xpp3.MavenXpp3Reader().read(reader);
			assertEquals("example", model.getGroupId());
			assertEquals("1", model.getVersion());
			assertEquals("plain", model.getArtifactId());
		}
	}
	@Test void invalidCoordinatesReportTheArtifactPath() throws Exception {
		var module = java.nio.file.Files.createDirectory(directory.resolve("broken"));
		var artifact = module.resolve("artifact.legio");
		java.nio.file.Files.writeString(artifact, "Artifact(version=\"1\") broken");
		var mojo = new InitMojo();
		var field = InitMojo.class.getDeclaredField("directory"); field.setAccessible(true); field.set(mojo, directory.toFile());
		var plugin = new org.apache.maven.model.Plugin(); plugin.setVersion("1.0.8");
		field = InitMojo.class.getDeclaredField("mojoExecution"); field.setAccessible(true);
		field.set(mojo, new org.apache.maven.plugin.MojoExecution(plugin, "init", "test"));
		var error = assertThrows(MojoExecutionException.class, mojo::execute);
		org.junit.jupiter.api.Assertions.assertTrue(error.getMessage().contains(artifact.toString()));
		org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.exists(module.resolve("pom.xml")));
	}
	@Test void readsModuleCoordinatesFromItsArtifact() throws Exception {
		var model = InitMojo.initialModuleModel("Artifact(version = \"1.4.3\", groupId = \"com.monentia.cardio\") inventario\n Dsl(name=\"Konos\", version=\"14.2.2\")");
		assertEquals("com.monentia.cardio", model.getGroupId());
		assertEquals("inventario", model.getArtifactId());
		assertEquals("1.4.3", model.getVersion());
	}
	@Test void readsPositionalCoordinatesFromItsArtifact() throws Exception {
		var model = InitMojo.initialModuleModel("Artifact(\n \"monet.forge\",\n \"1.0.0\"\n) archetype");
		assertEquals("monet.forge", model.getGroupId());
		assertEquals("archetype", model.getArtifactId());
		assertEquals("1.0.0", model.getVersion());
	}
	@Test void doesNotInventMissingPositionalVersion() {
		assertThrows(MojoExecutionException.class, () -> InitMojo.initialModuleModel("Artifact(\"monet.forge\") archetype"));
	}

	@Test void doesNotInventMissingModuleCoordinates() {
		assertThrows(MojoExecutionException.class, () -> InitMojo.initialModuleModel("Artifact(groupId=\"example\") server"));
	}
	@Test void readsKonosVersionWithoutConfusingOtherDsls() throws Exception {
		assertEquals("14.2.2", InitMojo.konosVersion("Dsl(name=\"Other\", version=\"1.0\")\nDsl(name=\"Konos\", version=\"14.2.2\") > Builder(generationPackage=\"box\")"));
		assertEquals("14.3.5", InitMojo.konosVersion("Dsl(\n version = \"14.3.5\", name = \"Konos\")"));
		assertEquals("14.2.2", InitMojo.konosVersion("Dsl(\"konos\", \"14.2.2\") > Builder(generationPackage=\"box\")"));
		assertEquals("14.2.2", InitMojo.konosVersion("Dsl(name=\"konos\", version=\"14.2.2\")"));
		assertEquals("14.2.2", InitMojo.konosVersion("Dsl(\"Other\", \"1\")\nDsl(\"Konos\", \"14.2.2\")"));
	}

	@Test void requiresAnExplicitKonosVersion() {
		assertThrows(MojoExecutionException.class, () -> InitMojo.konosVersion("Dsl(name=\"Konos\")"));
		assertThrows(MojoExecutionException.class, () -> InitMojo.konosVersion("Dsl(\"konos\")"));
	}
	@Test void otherDslsDoNotRequireKonos() throws Exception {
		org.junit.jupiter.api.Assertions.assertNull(InitMojo.konosVersion("Dsl(name=\"Other\", version=\"1.0\")"));
	}
}
