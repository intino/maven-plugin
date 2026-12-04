package io.intino.maven;

import org.apache.maven.execution.MavenExecutionRequest;
import org.apache.maven.model.Model;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.apache.maven.model.io.xpp3.MavenXpp3Writer;
import org.apache.maven.plugin.MojoExecutionException;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class AccessorPackager {
	private AccessorPackager() { }

	static List<Path> findPoms(Path arguments) throws MojoExecutionException {
		try {
			var lines = Files.readAllLines(arguments);
			int key = lines.indexOf("outputpath");
			if (key < 0 || key + 1 == lines.size() || lines.get(key + 1).isBlank())
				throw new MojoExecutionException("Missing outputpath in Konos arguments " + arguments);
			Path root = Path.of(lines.get(key + 1));
			if (!root.isAbsolute()) throw new MojoExecutionException("Accessor outputpath must be absolute: " + root);
			if (!Files.isDirectory(root)) return List.of();
			try (var directories = Files.list(root)) {
				return directories.filter(Files::isDirectory).map(dir -> dir.resolve("pom.xml"))
					.filter(Files::isRegularFile).sorted().toList();
			}
		} catch (java.io.IOException exception) { throw new MojoExecutionException("Cannot locate accessor projects from " + arguments, exception); }
	}

	static void configureRepositories(Path pom, Model server) throws MojoExecutionException {
		configureRepositories(pom, server, false);
	}

	static void configureRepositories(Path pom, Model server, boolean deploy) throws MojoExecutionException {
		try {
			Model model;
			try (var reader = Files.newBufferedReader(pom)) { model = new MavenXpp3Reader().read(reader); }
			for (var repository : server.getRepositories())
				if (model.getRepositories().stream().noneMatch(r -> repository.getId().equals(r.getId()))) model.addRepository(repository.clone());
			for (var repository : server.getPluginRepositories())
				if (model.getPluginRepositories().stream().noneMatch(r -> repository.getId().equals(r.getId()))) model.addPluginRepository(repository.clone());
			if (deploy) {
				if (server.getDistributionManagement() == null) throw new MojoExecutionException("Missing server distributionManagement");
				model.setDistributionManagement(server.getDistributionManagement().clone());
				boolean snapshot = model.getVersion() != null && model.getVersion().endsWith("-SNAPSHOT");
				var distribution = model.getDistributionManagement();
				var destination = snapshot && distribution.getSnapshotRepository() != null ? distribution.getSnapshotRepository() : distribution.getRepository();
				if (destination == null || destination.getId() == null || destination.getUrl() == null || destination.getUrl().isBlank())
					throw new MojoExecutionException("No valid " + (snapshot ? "snapshot/release" : "release") + " repository configured for accessor " + pom);
			}
			try (var writer = Files.newBufferedWriter(pom)) { new MavenXpp3Writer().write(writer, model); }
		} catch (Exception exception) { throw new MojoExecutionException("Cannot prepare accessor POM " + pom, exception); }
	}

	static List<String> command(String executable, Path pom, MavenExecutionRequest request) {
		return command(executable, pom, request, false);
	}

	static List<String> command(String executable, Path pom, MavenExecutionRequest request, boolean deploy) {
		var command = new ArrayList<String>();
		command.add(executable); command.add("--batch-mode"); command.add("-f"); command.add(pom.toAbsolutePath().toString());
		settings(command, "--settings", request.getUserSettingsFile());
		settings(command, "--global-settings", request.getGlobalSettingsFile());
		if (request.getLocalRepositoryPath() != null) command.add("-Dmaven.repo.local=" + request.getLocalRepositoryPath());
		if (request.isOffline()) command.add("--offline");
		command.add(deploy ? "deploy" : "package");
		return command;
	}

	private static void settings(List<String> command, String option, File file) {
		if (file != null && file.isFile()) { command.add(option); command.add(file.getAbsolutePath()); }
	}
}
