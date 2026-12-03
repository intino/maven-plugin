package io.intino.maven;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PackageJsonTest {
	@TempDir Path client;
	@Test void migrationWritesMavenCoordinatesAndPreservesNpmSettings() throws Exception {
		Path file = client.resolve("package.json");
		Files.writeString(file, "{\"name\":\"client\",\"version\":\"0\",\"scripts\":{\"build\":\"webpack\"}}");
		PackageJson.initializeMavenCoordinates(file, "Artifact(groupId=\"com.example\", version=\"2.0\") client-elements");
		var root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals("com.example", root.getAsJsonObject("maven").get("groupId").getAsString());
		assertEquals("client-elements", root.getAsJsonObject("maven").get("artifactId").getAsString());
		assertEquals("2.0", root.get("version").getAsString());
		assertEquals("webpack", root.getAsJsonObject("scripts").get("build").getAsString());
	}
	@Test void migratesLegacyReferenceWithoutBuildRecordsAndKeepsItsSelectedVersion() throws Exception {
		Files.writeString(client.resolve("package.json"), "{\"dependencies\":{\"alexandria-ui-elements\":\"file:.intino/web-artifacts/alexandria-ui-elements-7.6.1\",\"react\":\"19\"}}");
		Files.writeString(client.resolve("artifact.legio"), "WebArtifact(\"io.intino.alexandria\", \"ui-framework-elements\", \"7.4.25\") alexandria-ui-elements");
		PackageJson.migrateLegacyWebArtifacts(client);
		assertEquals("7.6.1", PackageJson.webArtifacts(client.resolve("package.json")).get(0).version());
		var dependencies = JsonParser.parseString(Files.readString(client.resolve("package.json"))).getAsJsonObject().getAsJsonObject("dependencies");
		assertFalse(dependencies.has("alexandria-ui-elements")); assertEquals("19", dependencies.get("react").getAsString());
		PackageJson.migrateLegacyWebArtifacts(client);
		assertEquals(1, PackageJson.webArtifacts(client.resolve("package.json")).size());
	}
	@Test void preservesPostinstallAndAddsPortableMavenHookOnlyOnce() throws Exception {
		Path file = client.resolve("package.json");
		Files.writeString(file, "{\"scripts\":{\"postinstall\":\"node existing.js\"}}");
		Path server = client.resolveSibling("server");
		PackageJson.enablePostinstall(client, server);
		PackageJson.enablePostinstall(client, server);
		var root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals("node existing.js && " + PackageJson.RESOLVE_SCRIPT, root.getAsJsonObject("scripts").get("postinstall").getAsString());
		assertEquals("../server", root.get("intinoServer").getAsString());
		assertTrue(Files.readString(client.resolve("res/intino/resolve-web-artifacts.cjs")).contains("intino:resolve-web-artifacts"));
	}
	@Test void recordsMavenCoordinatesWithoutAnNpmFileDependency() throws Exception {
		Path file = client.resolve("package.json");
		Files.writeString(file, "{\"dependencies\":{\"ui\":\"file:.intino/web-artifacts/ui-1\",\"react\":\"19\"}}");
		PackageJson.addWebArtifact(file, new WebArtifact("example", "ui-elements", "2", "ui"));
		var dependencies = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("dependencies");
		assertFalse(dependencies.has("ui")); assertEquals("19", dependencies.get("react").getAsString());
		assertEquals(java.util.List.of(new WebArtifact("example", "ui-elements", "2", "ui")), PackageJson.webArtifacts(file));
		assertEquals(client.resolve("node_modules/ui"), WebArtifactsMojo.target(client, "ui"));
		assertEquals(client.resolve("node_modules/@example/ui"), WebArtifactsMojo.target(client, "@example/ui"));
		assertThrows(org.apache.maven.plugin.MojoExecutionException.class, () -> WebArtifactsMojo.target(client, "../escape"));
	}
}
