package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InitMojoTest {
	@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory;
	@Test void initializesModuleWithoutKonos() throws Exception {
		var module = java.nio.file.Files.createDirectory(directory.resolve("plain"));
		java.nio.file.Files.writeString(module.resolve("artifact.legio"), "Artifact(groupId=\"example\", version=\"1\") plain");
		var mojo = new InitMojo();
		var field = InitMojo.class.getDeclaredField("directory"); field.setAccessible(true); field.set(mojo, directory.toFile());
		var plugin = new org.apache.maven.model.Plugin(); plugin.setVersion("1.0.5");
		field = InitMojo.class.getDeclaredField("mojoExecution"); field.setAccessible(true);
		field.set(mojo, new org.apache.maven.plugin.MojoExecution(plugin, "init", "test"));
		mojo.execute();
		org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.isRegularFile(directory.resolve("pom.xml")));
		var content = java.nio.file.Files.readString(module.resolve("pom.xml"));
		org.junit.jupiter.api.Assertions.assertFalse(content.contains("intinoBuilderVersion"));
	}
	@Test void readsModuleCoordinatesFromItsArtifact() throws Exception {
		var model = InitMojo.initialModuleModel("Artifact(version = \"1.4.3\", groupId = \"com.monentia.cardio\") inventario\n Dsl(name=\"Konos\", version=\"14.2.2\")");
		assertEquals("com.monentia.cardio", model.getGroupId());
		assertEquals("inventario", model.getArtifactId());
		assertEquals("1.4.3", model.getVersion());
	}

	@Test void doesNotInventMissingModuleCoordinates() {
		assertThrows(MojoExecutionException.class, () -> InitMojo.initialModuleModel("Artifact(groupId=\"example\") server"));
	}
	@Test void readsKonosVersionWithoutConfusingOtherDsls() throws Exception {
		assertEquals("14.2.2", InitMojo.konosVersion("Dsl(name=\"Other\", version=\"1.0\")\nDsl(name=\"Konos\", version=\"14.2.2\") > Builder(generationPackage=\"box\")"));
		assertEquals("14.3.5", InitMojo.konosVersion("Dsl(\n version = \"14.3.5\", name = \"Konos\")"));
	}

	@Test void requiresAnExplicitKonosVersion() {
		assertThrows(MojoExecutionException.class, () -> InitMojo.konosVersion("Dsl(name=\"Konos\")"));
	}
	@Test void otherDslsDoNotRequireKonos() throws Exception {
		org.junit.jupiter.api.Assertions.assertNull(InitMojo.konosVersion("Dsl(name=\"Other\", version=\"1.0\")"));
	}
}
