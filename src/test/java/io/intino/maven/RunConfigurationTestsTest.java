package io.intino.maven;

import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class RunConfigurationTestsTest {
	@TempDir Path module;

	@Test void libraryRunConfigurationsAreSkippedWithWarning() throws Exception {
		var model = new MavenXpp3Reader().read(new StringReader("<project><build><plugins><plugin><artifactId>maven-jar-plugin</artifactId></plugin></plugins></build></project>"));
		var warnings = new java.util.ArrayList<String>();
		assertTrue(RunConfigurationTests.create(model, "RunConfiguration local", module, warnings::add).isEmpty());
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).contains("mainClass"));
		assertNull(model.getBuild().getTestSourceDirectory());
		assertFalse(Files.exists(module.resolve("test")));
	}

	@Test void missingBuildDoesNotPreventImportingLibrary() throws Exception {
		assertTrue(RunConfigurationTests.create(new org.apache.maven.model.Model(), "RunConfiguration local", module).isEmpty());
	}

	@Test void invalidExplicitMainClassStillReportsAnError() throws Exception {
		var model = new MavenXpp3Reader().read(new StringReader("<project><build><plugins><plugin><artifactId>maven-jar-plugin</artifactId><configuration><archive><manifest><mainClass>invalid class</mainClass></manifest></archive></configuration></plugin></plugins></build></project>"));
		assertThrows(java.io.IOException.class, () -> RunConfigurationTests.create(model, "RunConfiguration local", module));
	}

	@Test void migratesLaunchersAndPreservesExistingSources() throws Exception {
		var model = new MavenXpp3Reader().read(new StringReader("""
			<project><build><testSourceDirectory>test</testSourceDirectory><plugins>
			<plugin><artifactId>maven-jar-plugin</artifactId><configuration><archive><manifest><mainClass>example.box.Main</mainClass></manifest></archive></configuration></plugin>
			</plugins></build></project>
			"""));
		String legio = """
			RunConfiguration local
			    vmOptions = "--add-opens=java.base/java.lang=ALL-UNNAMED"
			    Argument("url", "http://localhost:8080") // comment
			    // Argument("ignored", "value")
			    Argument("empty", "")
			RunConfiguration local-mysql
			    Argument("port", "8081")
			OtherDeclaration
			    Argument("outside", "ignored")
			""";
		var files = RunConfigurationTests.create(model, legio, module);
		assertEquals(2, files.size());
		String local = Files.readString(files.get(0));
		assertTrue(local.contains("MainTestLocal")); assertTrue(local.contains("url=http://localhost:8080"));
		assertTrue(local.contains("empty=")); assertTrue(local.contains("// VM options:"));
		assertFalse(local.contains("ignored="));
		assertEquals("MainTestLocalMysql.java", files.get(1).getFileName().toString());
		assertFalse(Files.readString(files.get(1)).contains("outside="));
		Path stub = module.resolve("test/example/box/Main.java");
		Files.writeString(stub, "package example.box; public class Main { public static void main(String[] args) {} }");
		assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, stub.toString(), files.get(0).toString(), files.get(1).toString()));
		Files.writeString(files.get(0), "user-owned launcher");
		assertTrue(RunConfigurationTests.create(model, legio, module).isEmpty());
		assertEquals("user-owned launcher", Files.readString(files.get(0)));
	}
}
