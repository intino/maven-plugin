package io.intino.maven;

import com.google.gson.Gson;
import org.apache.maven.plugin.MojoExecutionException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Module-level generation cache; changed models are always compiled with their full context. */
final class GenerationCache {
	@FunctionalInterface interface Action { void run() throws MojoExecutionException, IOException; }
	private record State(String inputs, Map<String, String> outputs) { }
	private record JavaFile(String hash, FileTime time) { }
	private GenerationCache() { }

	static boolean run(Path stateFile, List<Path> inputs, List<Path> outputs, String configuration, boolean force, Action action)
		throws IOException, MojoExecutionException {
		String fingerprint = fingerprint(inputs, configuration);
		if (!force && Files.isRegularFile(stateFile) && outputs.stream().allMatch(Files::isDirectory)) {
			try {
				State state = new Gson().fromJson(Files.readString(stateFile), State.class);
				if (state != null && fingerprint.equals(state.inputs()) && snapshot(outputs, true).equals(state.outputs())) return false;
			} catch (RuntimeException exception) { /* A corrupt cache is rebuilt, never treated as current. */ }
		}
		var java = new LinkedHashMap<Path, JavaFile>();
		var roots = new ArrayList<>(inputs); roots.addAll(outputs);
		for (Path file : files(roots)) if (file.toString().endsWith(".java"))
			java.put(file, new JavaFile(hash(file), Files.getLastModifiedTime(file)));
		Files.deleteIfExists(stateFile);
		try { action.run(); }
		finally {
			for (var entry : java.entrySet()) if (Files.isRegularFile(entry.getKey()) && hash(entry.getKey()).equals(entry.getValue().hash()))
				Files.setLastModifiedTime(entry.getKey(), entry.getValue().time());
		}
		// Some renderers create source skeletons or update Webpack; record their final content.
		State state = new State(fingerprint(inputs, configuration), snapshot(outputs, true));
		Files.createDirectories(stateFile.getParent());
		Path temporary = Files.createTempFile(stateFile.getParent(), "generation-", ".tmp");
		try {
			Files.writeString(temporary, new Gson().toJson(state));
			Files.move(temporary, stateFile, StandardCopyOption.REPLACE_EXISTING);
		} finally { Files.deleteIfExists(temporary); }
		return true;
	}

	private static String fingerprint(List<Path> inputs, String configuration) throws IOException {
		MessageDigest digest = digest();
		update(digest, "generation-cache-v1"); update(digest, configuration);
		for (var entry : snapshot(inputs, false).entrySet()) { update(digest, entry.getKey()); update(digest, entry.getValue()); }
		return HexFormat.of().formatHex(digest.digest());
	}

	private static Map<String, String> snapshot(List<Path> roots, boolean outputs) throws IOException {
		var result = new TreeMap<String, String>();
		for (Path root : roots) {
			Path normalized = root.toAbsolutePath().normalize();
			result.put(normalized.toString(), Files.isDirectory(normalized) ? "DIRECTORY" : Files.exists(normalized) ? "FILE" : "MISSING");
		}
		for (Path file : files(roots)) {
			// Export's POM is subsequently enriched with repositories/distribution by the plugin.
			result.put(file.toString(), outputs && file.getFileName().toString().equals("pom.xml") ? "POM" : hash(file));
		}
		return result;
	}

	private static List<Path> files(List<Path> roots) throws IOException {
		var result = new TreeSet<Path>();
		for (Path root : roots) {
			Path normalized = root.toAbsolutePath().normalize();
			if (Files.isRegularFile(normalized)) result.add(normalized);
			else if (Files.isDirectory(normalized)) Files.walkFileTree(normalized, new SimpleFileVisitor<>() {
				@Override public FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs) {
					String name = dir.getFileName().toString();
					return !dir.equals(normalized) && Set.of("node_modules", ".git", "target", "out", ".intino").contains(name)
						? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
				}
				@Override public FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) {
					if (attrs.isRegularFile()) result.add(file); return FileVisitResult.CONTINUE;
				}
			});
		}
		return new ArrayList<>(result);
	}

	private static MessageDigest digest() {
		try { return MessageDigest.getInstance("SHA-256"); }
		catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
	}

	private static String hash(Path file) throws IOException {
		var digest = digest();
		try (var input = Files.newInputStream(file)) {
			byte[] buffer = new byte[16384]; int count;
			while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	private static void update(MessageDigest digest, String value) {
		digest.update(value.getBytes(StandardCharsets.UTF_8)); digest.update((byte) 0);
	}
}
