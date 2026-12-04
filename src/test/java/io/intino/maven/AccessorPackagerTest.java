package io.intino.maven;

import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.model.Model;
import org.apache.maven.model.Repository;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class AccessorPackagerTest {
	@TempDir Path directory;
	@Test void releaseDeploysUsingTheServersDistributionInsteadOfGeneratedDefaults() throws Exception {
		Path pom = directory.resolve("pom.xml");
		Files.writeString(pom, "<project><modelVersion>4.0.0</modelVersion><groupId>example</groupId><artifactId>accessor</artifactId><version>1.0-SNAPSHOT</version><distributionManagement><repository><id>old</id><url>https://old.example</url></repository></distributionManagement></project>");
		var model = new Model(); var distribution = new org.apache.maven.model.DistributionManagement();
		var snapshot = new org.apache.maven.model.DeploymentRepository(); snapshot.setId("snapshots"); snapshot.setUrl("https://configured.example/snapshots");
		distribution.setSnapshotRepository(snapshot); model.setDistributionManagement(distribution);
		AccessorPackager.configureRepositories(pom, model, true);
		try (var reader = Files.newBufferedReader(pom)) {
			var accessor = new MavenXpp3Reader().read(reader);
			assertEquals("snapshots", accessor.getDistributionManagement().getSnapshotRepository().getId());
			assertNull(accessor.getDistributionManagement().getRepository());
			assertEquals("accessor", accessor.getArtifactId());
		}
		var command = AccessorPackager.command("mvn", pom, new DefaultMavenExecutionRequest(), true);
		assertEquals("deploy", command.get(command.size()-1));
		assertFalse(command.contains("intino:release-accessors"));
		Files.writeString(pom, Files.readString(pom).replace("1.0-SNAPSHOT", "1.0"));
		assertThrows(org.apache.maven.plugin.MojoExecutionException.class, () -> AccessorPackager.configureRepositories(pom, model, true));
	}

	@Test void discoversAccessorPomsInTheConfiguredOutputOnly() throws Exception {
		Path root = Files.createDirectories(directory.resolve("custom output"));
		Path pom = Files.createDirectories(root.resolve("rest#example-accessor")).resolve("pom.xml");
		Files.writeString(pom, "<project/>");
		Files.writeString(Files.createDirectories(pom.getParent().resolve("target/nested")).resolve("pom.xml"), "<project/>");
		Path arguments = directory.resolve("export.args");
		Files.writeString(arguments, "\noutputpath\n" + root + "\ncompilation.mode\nExport\n");
		assertEquals(java.util.List.of(pom), AccessorPackager.findPoms(arguments));
	}

	@Test void packagesWithSessionSettingsWithoutDeploying() throws Exception {
		var request = new DefaultMavenExecutionRequest();
		Path settings = directory.resolve("settings.xml"); Files.writeString(settings, "<settings/>");
		request.setUserSettingsFile(settings.toFile()); request.setOffline(true);
		request.setLocalRepositoryPath(directory.resolve("repository").toFile());
		var command = AccessorPackager.command("custom-mvn", directory.resolve("pom.xml"), request);
		assertEquals("custom-mvn", command.get(0)); assertEquals("package", command.get(command.size()-1));
		assertTrue(command.contains(settings.toString())); assertTrue(command.contains("--offline"));
		assertTrue(command.contains("-Dmaven.repo.local=" + directory.resolve("repository")));
		assertFalse(command.contains("deploy")); assertFalse(command.contains("intino:export"));
	}

	@Test void addsServerRepositoriesWithoutDuplicatingOrReplacingAccessorRepositories() throws Exception {
		Path pom = directory.resolve("pom.xml");
		Files.writeString(pom, "<project><modelVersion>4.0.0</modelVersion><groupId>example</groupId><artifactId>accessor</artifactId><version>1</version><repositories><repository><id>existing</id><url>https://existing.example</url></repository></repositories></project>");
		var server = new Model(); var repository = new Repository();
		repository.setId("intino"); repository.setUrl("https://artifactory.intino.io/artifactory/releases");
		server.addRepository(repository); server.addPluginRepository(repository.clone());
		AccessorPackager.configureRepositories(pom, server); AccessorPackager.configureRepositories(pom, server);
		try (var reader = Files.newBufferedReader(pom)) {
			var model = new MavenXpp3Reader().read(reader);
			assertEquals(2, model.getRepositories().size()); assertEquals(1, model.getPluginRepositories().size());
			assertEquals("accessor", model.getArtifactId());
		}
	}
}
