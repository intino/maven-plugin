package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Displays the package manager's vulnerability report without modifying dependencies. */
final class UiAudit {
	private UiAudit() { }

	static void auditClients(Path module, Path source, String executable, Log log) throws MojoExecutionException {
		if (!Files.isDirectory(source)) return;
		try (var files = Files.walk(source)) {
			var names = files.filter(path -> path.toString().endsWith(".tara") || path.toString().endsWith(".konos"))
				.flatMap(path -> ImportMojo.servicesIn(path).stream()).distinct().toList();
			for (String name : names) audit(true, module.resolveSibling(ImportMojo.kebabCase(name)), executable, log);
		} catch (IOException exception) { log.warn("No se pudieron localizar los clientes para auditar: " + exception.getMessage()); }
	}

	static void audit(boolean enabled, Path client, String executable, Log log) throws MojoExecutionException {
		if (!enabled || !Files.isRegularFile(client.resolve("package.json"))) return;
		log.info("Auditoría de dependencias UI en " + client + " (" + executable + " audit)");
		Process process = null;
		try {
			process = new ProcessBuilder(executable, "audit").directory(client.toFile()).inheritIO().start();
			if (!process.waitFor(120, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				log.warn("La auditoría UI superó 120 segundos; se continúa la generación.");
			} else if (process.exitValue() != 0) {
				log.warn("La auditoría UI devolvió código " + process.exitValue() + ". Revise el informe anterior: puede contener vulnerabilidades o un error de auditoría. La generación continúa.");
			}
		} catch (IOException exception) {
			log.warn("No se pudo ejecutar la auditoría UI: " + exception.getMessage());
		} catch (InterruptedException exception) {
			if (process != null) process.destroyForcibly();
			Thread.currentThread().interrupt();
			throw new MojoExecutionException("Auditoría UI interrumpida", exception);
		}
	}
}
