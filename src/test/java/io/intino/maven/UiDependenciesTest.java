package io.intino.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class UiDependenciesTest {
	@TempDir Path client;

	@Test void fseventsIsOptionalBeforeInstallingAndNextInstallIsSkipped() throws Exception {
		Files.writeString(client.resolve("package.json"), "{\"devDependencies\":{\"fsevents\":\"^2.1.2\"}}");
		Path npm = client.resolve("npm");
		Files.writeString(npm, """
			#!/bin/sh
			set -e
			node -e 'const p=require("./package.json");if(p.devDependencies.fsevents || p.optionalDependencies.fsevents !== "^2.1.2") process.exit(1);'
			echo install >> calls
			mkdir -p node_modules/.bin
			touch node_modules/.bin/webpack
			""");
		assertTrue(npm.toFile().setExecutable(true));
		var log = new SystemStreamLog();
		UiDependencies.install(client, npm.toString(), log);
		UiDependencies.install(client, npm.toString(), log);
		assertEquals(1, Files.readAllLines(client.resolve("calls")).size());
	}

	@Test void skipsReadyDependenciesButReinstallsAfterManifestLockOrMissingWebpack() throws Exception {
		Files.writeString(client.resolve("package.json"), "{}");
		Path npm = client.resolve("npm");
		Files.writeString(npm, "#!/bin/sh\necho install >> calls\nmkdir -p node_modules/.bin\ntouch node_modules/.bin/webpack\n[ -f package-lock.json ] || echo '{}' > package-lock.json\n");
		assertTrue(npm.toFile().setExecutable(true));
		var log = new SystemStreamLog();
		UiDependencies.install(client, npm.toString(), log);
		Files.writeString(client.resolve("App.js"), "changed source");
		UiDependencies.install(client, npm.toString(), log);
		assertEquals(1, Files.readAllLines(client.resolve("calls")).size());
		Files.writeString(client.resolve("package-lock.json"), "changed lock");
		UiDependencies.install(client, npm.toString(), log);
		Files.delete(client.resolve("node_modules/.bin/webpack"));
		UiDependencies.install(client, npm.toString(), log);
		Files.writeString(client.resolve("package.json"), "{\"version\":\"2\"}");
		UiDependencies.install(client, npm.toString(), log);
		assertEquals(4, Files.readAllLines(client.resolve("calls")).size());
	}

	@Test void failedReinstallInvalidatesPreviouslyReadyDependencies() throws Exception {
		Files.writeString(client.resolve("package.json"), "{}");
		Path npm = client.resolve("npm");
		String success = "#!/bin/sh\nmkdir -p node_modules/.bin\ntouch node_modules/.bin/webpack\n";
		Files.writeString(npm, success); assertTrue(npm.toFile().setExecutable(true));
		var log = new SystemStreamLog();
		UiDependencies.install(client, npm.toString(), log);
		Files.delete(client.resolve("node_modules/.bin/webpack"));
		Files.writeString(npm, success + "exit 7\n");
		assertThrows(MojoExecutionException.class, () -> UiDependencies.install(client, npm.toString(), log));
		assertFalse(Files.exists(client.resolve("node_modules/.intino-dependencies.sha256")));
		Files.writeString(npm, success + "touch retried\n");
		UiDependencies.install(client, npm.toString(), log);
		assertTrue(Files.exists(client.resolve("retried")));
	}

	@Test void failedInstallNeverMarksDependenciesReady() throws Exception {
		Files.writeString(client.resolve("package.json"), "{}");
		Path npm = client.resolve("npm");
		Files.writeString(npm, "#!/bin/sh\nmkdir -p node_modules\nexit 7\n");
		assertTrue(npm.toFile().setExecutable(true));
		assertThrows(MojoExecutionException.class, () -> UiDependencies.install(client, npm.toString(), new SystemStreamLog()));
		assertFalse(Files.exists(client.resolve("node_modules/.intino-dependencies.sha256")));
	}
}
