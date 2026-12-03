package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InitMojoTest {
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
		assertThrows(MojoExecutionException.class, () -> InitMojo.konosVersion("Dsl(name=\"Other\", version=\"1.0\")"));
	}
}
