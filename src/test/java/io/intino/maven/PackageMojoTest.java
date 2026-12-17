package io.intino.maven;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PackageMojoTest {
	@TempDir Path directory;

	@Test void reusesOutputUntilInputsChange() throws Exception {
		Path client = Files.createDirectories(directory.resolve("client"));
		Path source = client.resolve("App.js");
		Files.writeString(source, "version 1");
		Path output = Files.createDirectories(directory.resolve("output"));
		Files.writeString(output.resolve("bundle.js"), "bundle");
		Path stamp = directory.resolve("build/client.sha256");
		PackageMojo.writeFingerprint(client, stamp);
		assertFalse(PackageMojo.requiresBuild(client, output, stamp));
		Files.writeString(source, "version 1");
		assertFalse(PackageMojo.requiresBuild(client, output, stamp), "Rewriting identical content must not rebuild");
		Files.writeString(source, "version 2");
		assertTrue(PackageMojo.requiresBuild(client, output, stamp));
		PackageMojo.writeFingerprint(client, stamp);
		Files.delete(source);
		assertTrue(PackageMojo.requiresBuild(client, output, stamp), "Deleted sources must invalidate the build");
	}

	@Test void emptyOutputRequiresBuildEvenWithMatchingFingerprint() throws Exception {
		Path client = Files.createDirectories(directory.resolve("client"));
		Path output = Files.createDirectories(directory.resolve("output"));
		Path stamp = directory.resolve("build/client.sha256");
		PackageMojo.writeFingerprint(client, stamp);
		assertTrue(PackageMojo.requiresBuild(client, output, stamp));
	}
    @Test void packageUiUsesTheServerOutputWithoutOverwritingItWithStaleClientFiles() throws Exception {
        Path server = Files.createDirectories(directory.resolve("server"));
        Path source = Files.createDirectories(server.resolve("src"));
        Files.writeString(source.resolve("UI.tara"), "dsl Konos\nService SampleElements as UI\n");
        Path client = Files.createDirectories(directory.resolve("sample-elements"));
        Files.writeString(client.resolve("package.json"), "{\"name\":\"sample-elements\",\"version\":\"1.0.0\",\"maven\":{\"groupId\":\"example\"}}");
        Files.writeString(client.resolve("webpack.config.js"), "module.exports={output:{path:require('path').resolve(__dirname,'old-output'),filename:'bundle.js'}};\n");
        Files.createDirectories(client.resolve("old-output"));
        Files.writeString(client.resolve("old-output/bundle.js"), "stale");
        Files.writeString(client.resolve("build.cjs"), "const fs=require('fs'),path=require('path'),c=require('./webpack.config.js');fs.mkdirSync(c.output.path,{recursive:true});fs.writeFileSync(path.join(c.output.path,c.output.filename),'fresh');");
        Path npm = client.resolve("npm");
        Files.writeString(npm, "#!/bin/sh\necho \"$1\" >> calls\nif [ \"$1\" = install ]; then\n mkdir -p node_modules/.bin\n touch node_modules/.bin/webpack\nelse\n node build.cjs\nfi\n");
        assertTrue(npm.toFile().setExecutable(true));
        Path classes = directory.resolve("custom classes");
        var mojo = new PackageMojo();
        set(mojo, "projectDirectory", server.toFile());
        set(mojo, "sourceDirectory", source.toFile());
        set(mojo, "outputDirectory", classes.toFile());
        set(mojo, "buildDirectory", server.resolve("target").toFile());
        set(mojo, "npmExecutable", npm.toString());
        set(mojo, "buildScript", "build");
        set(mojo, "project", new org.apache.maven.project.MavenProject(new org.apache.maven.model.Model()));
        mojo.execute();
        Path target = classes.resolve("www/sample-elements");
        assertEquals(target, PackageMojo.webpackOutputDirectory(client));
        assertEquals("fresh", Files.readString(target.resolve("bundle.js")));
        assertEquals("stale", Files.readString(client.resolve("old-output/bundle.js")));
        assertTrue(Files.isRegularFile(server.resolve("target/intino/clients/sample-elements/target/sample-elements-1.0.0.jar")));
        mojo.execute();
        assertEquals(java.util.List.of("install", "run"), Files.readAllLines(client.resolve("calls")));
        assertEquals("fresh", Files.readString(target.resolve("bundle.js")));
    }

    private static void set(Object target, String name, Object value) throws Exception {
        var field = PackageMojo.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

}
