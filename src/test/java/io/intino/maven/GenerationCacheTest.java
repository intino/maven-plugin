package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class GenerationCacheTest {
	@TempDir Path directory;

	@Test void skipsIdenticalContentAndInvalidatesChangedDeletedAndMissingFiles() throws Exception {
		Path src = Files.createDirectories(directory.resolve("src"));
		Path model = src.resolve("Model.tara"); Files.writeString(model, "model v1");
		Path dependency = directory.resolve("dependency.jar"); Files.writeString(dependency, "dependency v1");
		Path gen = Files.createDirectories(directory.resolve("gen"));
		Path java = gen.resolve("Main.java"); Path state = directory.resolve("build/cache.json");
		var count = new AtomicInteger();
		GenerationCache.Action action = () -> { count.incrementAndGet(); Files.writeString(java, "class Main {}"); };
		List<Path> inputs = List.of(src, dependency), outputs = List.of(gen);
		assertTrue(GenerationCache.run(state, inputs, outputs, "builder=1", false, action));
		Files.writeString(model, "model v1");
		assertFalse(GenerationCache.run(state, inputs, outputs, "builder=1", false, action));
		Files.writeString(model, "model v2");
		assertTrue(GenerationCache.run(state, inputs, outputs, "builder=1", false, action));
		Files.writeString(dependency, "dependency v2");
		assertTrue(GenerationCache.run(state, inputs, outputs, "builder=1", false, action));
		assertTrue(GenerationCache.run(state, inputs, outputs, "builder=2", false, action));
		Files.delete(java);
		assertTrue(GenerationCache.run(state, inputs, outputs, "builder=2", false, action));
		Files.delete(model);
		assertTrue(GenerationCache.run(state, inputs, outputs, "builder=2", false, action));
		assertEquals(6, count.get());
	}

	@Test void forcedGenerationKeepsUnchangedJavaTimestamps() throws Exception {
		Path gen = Files.createDirectories(directory.resolve("gen"));
		Path java = gen.resolve("Main.java"); Files.writeString(java, "class Main {}");
		FileTime old = FileTime.fromMillis(123456000); Files.setLastModifiedTime(java, old);
		Path state = directory.resolve("cache/state.json");
		var action = (GenerationCache.Action) () -> Files.writeString(java, "class Main {}");
		GenerationCache.run(state, List.of(), List.of(gen), "config", false, action);
		assertTrue(GenerationCache.run(state, List.of(), List.of(gen), "config", true, action));
		assertEquals(old, Files.getLastModifiedTime(java));
		GenerationCache.run(state, List.of(), List.of(gen), "new config", false, () -> Files.writeString(java, "class Main { int changed; }"));
		assertNotEquals(old, Files.getLastModifiedTime(java));
	}

	@Test void failedGenerationDoesNotLeaveAValidCache() throws Exception {
		Path gen = Files.createDirectories(directory.resolve("gen"));
		Path state = directory.resolve("cache/state.json");
		GenerationCache.Action action = () -> Files.writeString(gen.resolve("Main.java"), "class Main {}");
		GenerationCache.run(state, List.of(), List.of(gen), "config", false, action);
		assertThrows(MojoExecutionException.class, () -> GenerationCache.run(state, List.of(), List.of(gen), "config", true,
			() -> { throw new MojoExecutionException("builder failed"); }));
		assertFalse(Files.exists(state));
		assertTrue(GenerationCache.run(state, List.of(), List.of(gen), "config", false, action));
	}

	@Test void accessorPackagingAndRepositoryEnrichmentDoNotInvalidateGeneration() throws Exception {
		Path accessor = Files.createDirectories(directory.resolve("accessors/rest#api"));
		Path pom = accessor.resolve("pom.xml");
		GenerationCache.Action action = () -> Files.writeString(pom, "<project/>");
		Path state = directory.resolve("cache/export.json");
		GenerationCache.run(state, List.of(), List.of(accessor), "config", false, action);
		Files.writeString(pom, "<project><repositories/></project>");
		Files.writeString(Files.createDirectories(accessor.resolve("target")).resolve("accessor.jar"), "jar");
		assertFalse(GenerationCache.run(state, List.of(), List.of(accessor), "config", false, action));
		Files.delete(pom);
		assertTrue(GenerationCache.run(state, List.of(), List.of(accessor), "config", false, action));
	}

	@Test void modesHaveIndependentStateAndCorruptStateIsRegenerated() throws Exception {
		Path gen = Files.createDirectories(directory.resolve("gen"));
		Path build = directory.resolve("cache/build.json"), ui = directory.resolve("cache/ui.json");
		GenerationCache.Action action = () -> Files.writeString(gen.resolve("Main.java"), "class Main {}");
		assertTrue(GenerationCache.run(build, List.of(), List.of(gen), "config", false, action));
		assertTrue(GenerationCache.run(ui, List.of(), List.of(gen), "config", false, action));
		assertFalse(GenerationCache.run(build, List.of(), List.of(gen), "config", false, action));
		Files.writeString(build, "broken JSON");
		assertTrue(GenerationCache.run(build, List.of(), List.of(gen), "config", false, action));
	}
}
