package io.intino.maven;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PackageJsonTest {
	@TempDir Path client;
	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"dependencies", "devDependencies"})
	void fseventsBecomesOptionalAndKeepsItsVersion(String section) throws Exception {
		Path file = client.resolve("package.json");
		Files.writeString(file, "{\"" + section + "\":{\"fsevents\":\"^2.1.2\",\"other\":\"1\"},\"scripts\":{\"build\":\"webpack\"}}");
		assertTrue(PackageJson.makeFseventsOptional(file));
		var root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertFalse(root.getAsJsonObject(section).has("fsevents"));
		assertEquals("1", root.getAsJsonObject(section).get("other").getAsString());
		assertEquals("^2.1.2", root.getAsJsonObject("optionalDependencies").get("fsevents").getAsString());
		assertEquals("webpack", root.getAsJsonObject("scripts").get("build").getAsString());
		String saved = Files.readString(file);
		assertFalse(PackageJson.makeFseventsOptional(file));
		assertEquals(saved, Files.readString(file));
	}
	@Test void explicitOptionalVersionWinsAndUnrelatedManifestsAreUntouched() throws Exception {
		Path file = client.resolve("package.json");
		Files.writeString(file, "{\"devDependencies\":{\"fsevents\":\"1\"},\"optionalDependencies\":{\"fsevents\":\"2\",\"other\":\"3\"}}");
		PackageJson.makeFseventsOptional(file);
		var optional = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("optionalDependencies");
		assertEquals("2", optional.get("fsevents").getAsString());
		assertEquals("3", optional.get("other").getAsString());
		String json = "{ \"dependencies\": {\"react\": \"19\"} }";
		Files.writeString(file, json);
		assertFalse(PackageJson.makeFseventsOptional(file));
		assertEquals(json, Files.readString(file));
	}
	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"{}", "{\"dependencies\":{\"react\":\"19\"}}"})
	void recoversMissingWebArtifactMetadataFromLegacyClient(String json) throws Exception {
		Path file = client.resolve("package.json");
		Files.writeString(file, json);
		Files.writeString(client.resolve("artifact.legio"), "WebArtifact(\"io.intino.alexandria\", \"ui-framework-elements\", \"7.4.25\") alexandria-ui-elements");
		PackageJson.migrateLegacyWebArtifacts(client);
		assertEquals(java.util.List.of(new WebArtifact("io.intino.alexandria", "ui-framework-elements", "7.4.25", "alexandria-ui-elements")), PackageJson.webArtifacts(file));
		Files.delete(client.resolve("artifact.legio"));
		String saved = Files.readString(file);
		PackageJson.migrateLegacyWebArtifacts(client);
		assertEquals(saved, Files.readString(file));
	}
	@org.junit.jupiter.params.ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(strings = {"{}", "{\"ui\":{\"groupId\":\"example\",\"artifactId\":\"ui-elements\",\"version\":\"2\"}}"})
	void explicitMetadataIsAuthoritativeEvenWhenEmpty(String metadata) throws Exception {
		Path file = client.resolve("package.json");
		String json = "{\"intinoWebArtifacts\":" + metadata + "}";
		Files.writeString(file, json);
		Files.writeString(client.resolve("artifact.legio"), "WebArtifact(\"example\", \"ui-elements\", \"1\") ui\nWebArtifact(\"example\", \"other\", \"1\") other");
		PackageJson.migrateLegacyWebArtifacts(client);
		assertEquals(json, Files.readString(file));
	}
	@Test void migratedClientPackagesWithoutLegioAndKeepsItsNpmVersion() throws Exception {
		Path file = client.resolve("package.json"), legio = client.resolve("artifact.legio");
		Files.writeString(file, "{\"name\":\"client-elements\",\"version\":\"3.0\",\"dependencies\":{\"ui\":\"file:.intino/web-artifacts/ui-2\"}}");
		Files.writeString(legio, "Artifact(groupId=\"com.example\", version=\"1.0\") client-elements\nWebArtifact(\"example\", \"ui-elements\", \"1\") ui");
		PackageJson.migrateLegacyMavenCoordinates(client);
		PackageJson.migrateLegacyWebArtifacts(client);
		Files.delete(legio);
		PackageJson.migrateLegacyMavenCoordinates(client);
		PackageJson.migrateLegacyWebArtifacts(client);
		var pom = ClientPackage.create(client, client.resolve("build"), null);
		try (var reader = Files.newBufferedReader(pom)) {
			var model = new org.apache.maven.model.io.xpp3.MavenXpp3Reader().read(reader);
			assertEquals("com.example", model.getGroupId()); assertEquals("3.0", model.getVersion());
		}
		assertEquals("2", PackageJson.webArtifacts(file).get(0).version());
	}

	@Test void existingMavenCoordinatesDoNotReadLegacyConfiguration() throws Exception {
		Path file = client.resolve("package.json");
		String json = "{\"maven\":{\"groupId\":\"current.group\",\"artifactId\":\"current-name\"}}";
		Files.writeString(file, json); Files.writeString(client.resolve("artifact.legio"), "not valid Legio");
		PackageJson.migrateLegacyMavenCoordinates(client);
		assertEquals(json, Files.readString(file));
	}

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
