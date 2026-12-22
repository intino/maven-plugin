package io.intino.maven;

import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.artifact.resolver.ArtifactResolutionResult;
import org.apache.maven.project.MavenProject;
import org.apache.maven.repository.RepositorySystem;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.JarEntry;
import static org.junit.jupiter.api.Assertions.*;

class PackageClientDependenciesTest {
	@TempDir Path directory;

	@ParameterizedTest @CsvSource({"npm, false", "pnpm, false", "npm, true", "pnpm, true"})
	void cleanClientInstallsDevDependenciesAndRestoresWebArtifactsBeforeBuilding(String executable, boolean missingMetadata) throws Exception {
		Path server = Files.createDirectories(directory.resolve("server/src")).getParent();
		Files.writeString(server.resolve("src/UI.tara"), "Service ClientElements as UI");
		Path client = Files.createDirectories(directory.resolve("client-elements"));
		Files.writeString(client.resolve("package.json"), missingMetadata
			? "{\"name\":\"client-elements\",\"version\":\"1\",\"maven\":{\"groupId\":\"example\"}}"
			: "{\"name\":\"client-elements\",\"version\":\"1\",\"maven\":{\"groupId\":\"example\"},\"intinoWebArtifacts\":{\"ui\":{\"groupId\":\"example\",\"artifactId\":\"ui\",\"version\":\"1\"}}}");
		if (missingMetadata) Files.writeString(client.resolve("artifact.legio"), "WebArtifact(\"example\", \"ui\", \"1\") ui");
		Files.writeString(client.resolve("webpack.config.js"), "module.exports = { output: { path: \"" + client.resolve("dist") + "\" } }");
		Path npm = directory.resolve(executable);
		Files.writeString(npm, """
			#!/bin/sh
			set -e
			case "$1" in
			 install)
			  case "$0" in */pnpm) [ "$2" = --prod=false ];; *) [ "$2" = --include=dev ]; [ "$3" = --no-audit ];; esac
			  mkdir -p node_modules/.bin
			  touch node_modules/.bin/webpack
			  rm -f node_modules/ui/asset.txt
			  echo installed > dependencies-installed
			  ;;
			 run)
			  [ "$2" = build ]
			  [ -f dependencies-installed ]
			  grep -qx restored node_modules/ui/asset.txt
			  node -e 'const fs=require("fs"),p=require("path"),out=require("./webpack.config.js").output.path;fs.mkdirSync(out,{recursive:true});fs.writeFileSync(p.join(out,"app.js"),"bundle"+String.fromCharCode(10));'
			  ;;
			 *) exit 99;;
			esac
			""");
		assertTrue(npm.toFile().setExecutable(true));
		Path web = directory.resolve("ui.jar");
		try (var jar = new JarOutputStream(Files.newOutputStream(web))) {
			jar.putNextEntry(new JarEntry("asset.txt")); jar.write("restored\n".getBytes()); jar.closeEntry();
		}
		var artifact = new DefaultArtifact("example", "ui", "1", "compile", "jar", null, new DefaultArtifactHandler("jar"));
		artifact.setFile(web.toFile());
		var repository = (RepositorySystem) Proxy.newProxyInstance(RepositorySystem.class.getClassLoader(), new Class[]{RepositorySystem.class},
			(proxy, method, args) -> switch (method.getName()) {
				case "createArtifact" -> artifact;
				case "resolve" -> { var result = new ArtifactResolutionResult(); result.addArtifact(artifact); yield result; }
				default -> throw new UnsupportedOperationException(method.getName());
			});
		var mojo = new PackageMojo();
		set(mojo, "projectDirectory", server.toFile()); set(mojo, "sourceDirectory", server.resolve("src").toFile());
		set(mojo, "outputDirectory", server.resolve("classes").toFile()); set(mojo, "buildDirectory", server.resolve("build").toFile());
		set(mojo, "project", new MavenProject()); set(mojo, "repositorySystem", repository); set(mojo, "repositories", List.of());
		set(mojo, "npmExecutable", npm.toString()); set(mojo, "buildScript", "build");
		assertFalse(Files.exists(client.resolve("node_modules")));
		mojo.execute();
		assertEquals("bundle\n", Files.readString(server.resolve("classes/www/client-elements/app.js")));
		Path jar = server.resolve("build/intino/clients/client-elements/target/client-elements-1.jar");
		try (var archive = new JarFile(jar.toFile())) { assertNotNull(archive.getJarEntry("META-INF/maven/example/client-elements/pom.properties")); }
	}

	private static void set(PackageMojo mojo, String name, Object value) throws Exception {
		var field = PackageMojo.class.getDeclaredField(name); field.setAccessible(true); field.set(mojo, value);
	}
}
