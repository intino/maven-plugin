package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Keeps package-manager dependencies ready independently of Maven-provided WebArtifacts. */
final class UiDependencies {
	private static final List<String> INPUTS = List.of("package.json", "package-lock.json", "npm-shrinkwrap.json", "pnpm-lock.yaml", "pnpm-workspace.yaml", "yarn.lock", ".npmrc");
	private UiDependencies() { }

	static void install(Path client, String executable, Log log) throws MojoExecutionException {
		Path marker = client.resolve("node_modules/.intino-dependencies.sha256");
		try {
			if (PackageJson.makeFseventsOptional(client.resolve("package.json")))
				log.info("fsevents pasa a optionalDependencies para permitir la instalación en Linux y Windows");
			boolean webpack = Files.isRegularFile(client.resolve("node_modules/.bin/webpack")) || Files.isRegularFile(client.resolve("node_modules/.bin/webpack.cmd"));
			if (webpack && Files.isRegularFile(marker) && Files.readString(marker).equals(fingerprint(client, executable))) {
				log.info("Client dependencies are up to date; skipping install in " + client);
				return;
			}
			Files.deleteIfExists(marker);
		} catch (IOException exception) { throw new MojoExecutionException("Cannot inspect client dependencies in " + client, exception); }
		log.info("Installing client dependencies in " + client);
		ToolRunner.runCommand(installCommand(executable), client);
		try {
			Files.createDirectories(marker.getParent());
			Files.writeString(marker, fingerprint(client, executable));
		} catch (IOException exception) { throw new MojoExecutionException("Cannot save client dependency fingerprint in " + client, exception); }
	}

	static List<String> installCommand(String executable) {
		String name = Path.of(executable).getFileName().toString();
		return name.startsWith("pnpm") ? List.of(executable, "install", "--prod=false")
			: List.of(executable, "install", "--include=dev", "--no-audit");
	}

	private static String fingerprint(Path client, String executable) throws IOException {
		try {
			var digest = MessageDigest.getInstance("SHA-256");
			for (String argument : installCommand(executable)) digest.update(argument.getBytes(java.nio.charset.StandardCharsets.UTF_8));
			for (String name : INPUTS) {
				digest.update(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
				Path input = client.resolve(name);
				if (Files.isRegularFile(input)) digest.update(Files.readAllBytes(input));
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("SHA-256 is not available", exception); }
	}
}
