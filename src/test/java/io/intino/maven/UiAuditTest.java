package io.intino.maven;

import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class UiAuditTest {
	@TempDir Path client;

	@Test void runsAuditInClientAndReportsFindingsWithoutFailing() throws Exception {
		Files.writeString(client.resolve("package.json"), "{}");
		Path executable = client.resolve("fake-npm");
		Files.writeString(executable, "#!/bin/sh\n[ \"$1\" = audit ] || exit 99\npwd > audit-directory\necho 'test audit report'\nexit 1\n");
		assertTrue(executable.toFile().setExecutable(true));
		assertDoesNotThrow(() -> UiAudit.audit(true, client, executable.toString(), new SystemStreamLog()));
		assertEquals(client.toRealPath().toString(), Files.readString(client.resolve("audit-directory")).strip());
	}

	@Test void disabledAuditDoesNotLaunchPackageManager() throws Exception {
		Files.writeString(client.resolve("package.json"), "{}");
		Path executable = client.resolve("fake-pnpm");
		Files.writeString(executable, "#!/bin/sh\ntouch audit-was-run\n");
		assertTrue(executable.toFile().setExecutable(true));
		UiAudit.audit(false, client, executable.toString(), new SystemStreamLog());
		assertFalse(Files.exists(client.resolve("audit-was-run")));
	}
}
