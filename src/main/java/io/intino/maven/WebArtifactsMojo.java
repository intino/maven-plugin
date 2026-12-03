package io.intino.maven;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.artifact.resolver.ArtifactResolutionRequest;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.repository.RepositorySystem;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Reinstalls Maven-provided WebArtifacts after a package manager has pruned node_modules. */
@Mojo(name = "resolve-web-artifacts", defaultPhase = LifecyclePhase.INITIALIZE, threadSafe = true)
public final class WebArtifactsMojo extends AbstractMojo {
	@Parameter(defaultValue = "${project.basedir}", readonly = true)
	private File projectDirectory;
	@Parameter(defaultValue = "${project.build.directory}/intino/web-artifacts.tsv")
	private File webArtifactsFile;
	@Parameter(defaultValue = "${localRepository}", readonly = true, required = true)
	private ArtifactRepository localRepository;
	@Parameter(defaultValue = "${project.remoteArtifactRepositories}", readonly = true)
	private List<ArtifactRepository> repositories;
	@Component private RepositorySystem repositorySystem;

	@Override public void execute() throws MojoExecutionException {
		Path source = projectDirectory.toPath().resolve("src");
		if (Files.isDirectory(source)) try (var models = Files.walk(source)) {
			var clients = models.filter(path -> path.toString().endsWith(".tara") || path.toString().endsWith(".konos"))
				.flatMap(path -> ImportMojo.servicesIn(path).stream()).distinct().toList();
			for (String client : clients) {
				Path clientDirectory = projectDirectory.toPath().resolveSibling(ImportMojo.kebabCase(client));
				installClient(clientDirectory, repositorySystem, localRepository, repositories);
				if (Files.isRegularFile(clientDirectory.resolve("package.json")) && !PackageJson.webArtifacts(clientDirectory.resolve("package.json")).isEmpty())
					PackageJson.enablePostinstall(clientDirectory, projectDirectory.toPath());
			}
		} catch (IOException exception) { throw new MojoExecutionException("Cannot inspect UI clients", exception); }
		Path file = webArtifactsFile.toPath();
		if (!Files.isRegularFile(file)) { getLog().debug("No legacy WebArtifact build records found"); return; }
		try (var lines = Files.lines(file)) {
			for (String line : lines.distinct().toList()) install(line);
		} catch (IOException exception) { throw new MojoExecutionException("Cannot read " + file, exception); }
	}

	private void install(String line) throws MojoExecutionException {
		String[] values = line.split("\\t", -1);
		if (values.length != 5) throw new MojoExecutionException("Invalid WebArtifact record: " + line);
		try {
			Artifact artifact = repositorySystem.createArtifact(values[1], values[2], values[3], "jar");
			var result = repositorySystem.resolve(new ArtifactResolutionRequest().setArtifact(artifact).setRemoteRepositories(repositories).setLocalRepository(localRepository));
			if (!result.isSuccess()) throw new MojoExecutionException("Unable to resolve " + values[1] + ":" + values[2] + ":" + values[3]);
			Path client = Path.of(values[0]);
			// Persistent package.json metadata takes precedence over old build records.
			if (Files.isRegularFile(client.resolve("package.json")) && PackageJson.webArtifacts(client.resolve("package.json")).stream().anyMatch(dependency -> dependency.packageName().equals(values[4]))) return;
			Path target = target(client, values[4]);
			ImportMojo.unpack(artifact.getFile().toPath(), target);
			PackageJson.addWebArtifact(client.resolve("package.json"), new WebArtifact(values[1], values[2], values[3], values[4]));
			PackageJson.enablePostinstall(client, projectDirectory.toPath());
			getLog().info("Resolved WebArtifact " + values[1] + ":" + values[2] + ":" + values[3] + " into " + target);
		} catch (MojoExecutionException exception) { throw exception; }
		catch (Exception exception) { throw new MojoExecutionException("Cannot install WebArtifact " + line, exception); }
	}

	static Path target(Path client, String name) throws MojoExecutionException {
		if (!name.matches("(?:@[A-Za-z0-9_.-]+/)?[A-Za-z0-9_][A-Za-z0-9_.-]*")) throw new MojoExecutionException("Invalid WebArtifact package name: " + name);
		return client.toAbsolutePath().normalize().resolve("node_modules").resolve(name);
	}

	static void installClient(Path client, RepositorySystem system, ArtifactRepository local, List<ArtifactRepository> repositories) throws MojoExecutionException {
		Path file = client.resolve("package.json");
		if (!Files.isRegularFile(file)) return;
		try {
			PackageJson.migrateLegacyMavenCoordinates(client);
			PackageJson.migrateLegacyWebArtifacts(client);
			for (var dependency : PackageJson.webArtifacts(file)) {
				Artifact artifact = system.createArtifact(dependency.groupId(), dependency.artifactId(), dependency.version(), "jar");
				var result = system.resolve(new ArtifactResolutionRequest().setArtifact(artifact).setRemoteRepositories(repositories).setLocalRepository(local));
				if (!result.isSuccess()) throw new MojoExecutionException("Cannot resolve WebArtifact " + dependency);
				ImportMojo.unpack(artifact.getFile().toPath(), target(client, dependency.packageName()));
			}
		} catch (IOException | RuntimeException exception) { throw new MojoExecutionException("Cannot install WebArtifacts from " + file, exception); }
	}
}
