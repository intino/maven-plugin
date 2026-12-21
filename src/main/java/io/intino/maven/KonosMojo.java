package io.intino.maven;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.artifact.resolver.ArtifactResolutionRequest;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.repository.RepositorySystem;
import org.apache.maven.project.MavenProject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

abstract class KonosMojo extends AbstractMojo {
	@Parameter
	private String intinoBuilderVersion;
	/** Explicit opt-in for compatibility with legacy Legio-managed builds. */
	@Parameter(defaultValue = "false")
	private boolean useLegioSettings;
	@Parameter(property = "intino.auditUi", defaultValue = "true")
	private boolean auditUi;
	@Parameter(property = "intino.npmExecutable", defaultValue = "npm")
	private String npmExecutable;
	@Parameter(property = "intino.incremental", defaultValue = "true")
	private boolean incremental;
	@Parameter(property = "intino.forceGeneration", defaultValue = "false")
	private boolean forceGeneration;
	@Parameter(defaultValue = "${project}", readonly = true, required = true)
	private MavenProject project;
	@Parameter(defaultValue = "${project.basedir}", readonly = true)
	private File projectDirectory;
	@Parameter(defaultValue = "${project.build.directory}", readonly = true)
	private File buildDirectory;
	@Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true)
	private File outputDirectory;
	@Parameter(defaultValue = "${project.groupId}", readonly = true)
	private String groupId;
	@Parameter(defaultValue = "${project.artifactId}", readonly = true)
	private String artifactId;
	@Parameter(defaultValue = "${project.version}", readonly = true)
	private String version;
	/** Intino models conventionally live in src, independently of Maven Java sources. */
	@Parameter(defaultValue = "${project.basedir}/src", readonly = true)
	private File sourceDirectory;
	@Parameter(defaultValue = "${project.basedir}/gen")
	private File generatedSourcesDirectory;
	/** Exported accessor projects are kept outside the server's generated Java sources. */
	@Parameter(defaultValue = "${project.build.directory}/intino/accessors")
	private File accessorsDirectory;
	/** Legacy Builder generationPackage suffix. It is appended to the artifact Java package. */
	@Parameter
	private String generationPackage;
	@Parameter
	private String moduleParameters;
	/** Maven coordinates of the application archetype, when Konos extends its base box. */
	@Parameter
	private String archetype;
	@Parameter(defaultValue = "${project.build.resources[0].directory}", readonly = true)
	private File resourcesDirectory;
	/** Existing Konos arguments file; when supplied it is passed unchanged to the builder. */
	@Parameter
	private File argumentsFile;
	@Parameter(defaultValue = "${localRepository}", readonly = true, required = true)
	private ArtifactRepository localRepository;
	@Parameter(defaultValue = "${project.remoteArtifactRepositories}", readonly = true)
	private List<ArtifactRepository> repositories;
	@Component
	private RepositorySystem repositorySystem;

	final Path execute(String mode) throws MojoExecutionException {
		if (skipKonos()) return null;
		File konos = resolveBuilder();
		Path arguments = argumentsFile == null ? createArgumentsFile(mode) : argumentsFile.toPath();
		if (!Files.isRegularFile(arguments)) throw new MojoExecutionException("Konos arguments file not found: " + arguments);
		try { generateIncrementally(mode, konos.toPath(), arguments); }
		catch (IOException exception) { throw new MojoExecutionException("Cannot maintain incremental Konos state", exception); }
		if (auditUi && ("Build".equals(mode) || "OnlyElements".equals(mode)))
			UiAudit.auditClients(projectDirectory.toPath(), sourceDirectory.toPath(), npmExecutable, getLog());
		return arguments;
	}

	private void generateIncrementally(String mode, Path builder, Path arguments) throws IOException, MojoExecutionException {
		var inputs = new ArrayList<Path>();
		inputs.add(builder); inputs.add(arguments); inputs.add(sourceDirectory.toPath());
		inputs.add(projectDirectory.toPath().resolve("pom.xml"));
		if (resourcesDirectory != null) inputs.add(resourcesDirectory.toPath());
		var lines = Files.readAllLines(arguments);
		int separator = lines.indexOf("");
		for (String line : lines.subList(0, separator < 0 ? 0 : separator)) {
			int flag = line.lastIndexOf('#');
			inputs.add(projectDirectory.toPath().resolve(flag < 0 ? line : line.substring(0, flag)));
		}
		var outputs = new ArrayList<Path>();
		if (!"OnlyElements".equals(mode)) {
			int output = lines.indexOf("outputpath");
			if (output < 0 || output + 1 >= lines.size()) throw new MojoExecutionException("Missing outputpath in " + arguments);
			outputs.add(projectDirectory.toPath().resolve(lines.get(output + 1)));
		}
		if (!"Export".equals(mode) && Files.isDirectory(sourceDirectory.toPath())) try (var files = Files.walk(sourceDirectory.toPath())) {
			var services = files.filter(path -> path.toString().endsWith(".tara") || path.toString().endsWith(".konos"))
				.flatMap(path -> ImportMojo.servicesIn(path).stream()).distinct().toList();
			for (String service : services) {
				Path client = projectDirectory.toPath().resolveSibling(ImportMojo.kebabCase(service));
				inputs.add(client.resolve("src")); inputs.add(client.resolve("res"));
				inputs.add(client.resolve("package.json")); inputs.add(client.resolve("webpack.config.js"));
				outputs.add(client.resolve("gen"));
			}
		}
		var configuration = new java.io.StringWriter();
		new org.apache.maven.model.io.xpp3.MavenXpp3Writer().write(configuration, project.getModel());
		for (Artifact dependency : project.getArtifacts().stream().sorted(java.util.Comparator.comparing(Artifact::getId)).toList()) {
			configuration.append('\n').append(dependency.getId());
			if (dependency.getFile() != null) inputs.add(dependency.getFile().toPath());
		}
		boolean generated = GenerationCache.run(buildDirectory.toPath().resolve("intino/generation/" + mode.toLowerCase(java.util.Locale.ROOT) + ".json"),
			inputs, outputs, mode + "\n" + configuration, forceGeneration || !incremental, () -> {
				ToolRunner.run(builder.toFile(), projectDirectory.toPath(), List.of(arguments.toAbsolutePath().toString(), "true"));
				if ("Build".equals(mode) || "OnlyElements".equals(mode))
					DevUiOutput.configureClients(projectDirectory.toPath(), sourceDirectory.toPath(), outputDirectory.toPath());
			});
		getLog().info(generated ? "Generación Konos completada: " + mode : "Konos " + mode + " actualizado: se omite la generación (sin cambios)");
	}

	private File resolveBuilder() throws MojoExecutionException {
		String builderVersion = currentBuilderVersion();
		try {
			getLog().info("Konos builder: " + builderVersion);
			Artifact artifact = repositorySystem.createArtifact("io.intino", "konos", builderVersion, "jar");
			var result = repositorySystem.resolve(new ArtifactResolutionRequest()
				.setArtifact(artifact).setRemoteRepositories(repositories).setLocalRepository(localRepository));
			if (!result.isSuccess()) throw new MojoExecutionException("Unable to resolve io.intino:konos:" + builderVersion + ": " + result.getExceptions());
			return artifact.getFile();
		} catch (Exception exception) {
			throw new MojoExecutionException("Cannot resolve io.intino:konos:" + builderVersion, exception);
		}
	}

	protected final boolean skipKonos() throws MojoExecutionException {
		if (currentBuilderVersion() != null) return false;
		getLog().info("Módulo sin Konos configurado; se omite la generación Konos");
		return true;
	}

	private String currentBuilderVersion() throws MojoExecutionException {
		Path legio = projectDirectory.toPath().resolve("artifact.legio");
		if (useLegioSettings && Files.isRegularFile(legio)) {
			try { return InitMojo.konosVersion(Files.readString(legio)); }
			catch (IOException exception) { throw new MojoExecutionException("Cannot read Konos version from " + legio, exception); }
		}
		if (intinoBuilderVersion == null || intinoBuilderVersion.isBlank()) return null;
		return intinoBuilderVersion;
	}

	private Path createArgumentsFile(String mode) throws MojoExecutionException {
		try {
			Path generated = buildDirectory.toPath().resolve("intino").resolve(mode.toLowerCase() + ".args");
			Files.createDirectories(generated.getParent());
			Path output = "Export".equals(mode)
				? (accessorsDirectory == null ? buildDirectory.toPath().resolve("intino/accessors") : accessorsDirectory.toPath())
				: generatedSourcesDirectory.toPath();
			Files.createDirectories(output);
			var values = new ArrayList<String>();
			try (var files = Files.walk(sourceDirectory.toPath())) {
				files.filter(path -> path.toString().endsWith(".konos") || path.toString().endsWith(".tara"))
					.sorted()
					.forEach(path -> values.add(path.toAbsolutePath() + "#true"));
			}
			Path intinoProject = intinoProjectDirectory();
			Path intinoDirectory = intinoProject.resolve(".intino");
			values.add("");
			values.addAll(List.of("def.file", "", "project", intinoProject.getFileName().toString(), "module", artifactId,
				"project.path", intinoProject.toString(), "intino.project.path", intinoDirectory.toString(), "module.path", projectDirectory.getAbsolutePath(),
				"outputpath", output.toString(), "final_outputpath", outputDirectory.getAbsolutePath(),
				"res.path", resourcesDirectory == null ? projectDirectory.toPath().resolve("src/main/resources").toString() : resourcesDirectory.getAbsolutePath(),
				"repository.path", localRepository.getBasedir(), "src.path", sourceDirectory.getAbsolutePath(),
				"make", "false", "test.module", "false", "encoding", "UTF-8",
				"groupId", groupId, "artifactId", artifactId, "version", version,
				"generation.package", generationPackage()));
			String parameters = moduleParameters == null || moduleParameters.isBlank() ? importedSetting("moduleParameters") : moduleParameters;
			if (parameters != null && !parameters.isBlank()) values.addAll(List.of("module.parameters", parameters));
			if (archetype != null && !archetype.isBlank()) values.addAll(List.of("archetype", archetype));
			values.addAll(List.of("phase", "COMPILE", "compilation.mode", mode));
			Files.writeString(generated, String.join("\n", values) + "\n");
			return generated;
		} catch (IOException exception) { throw new MojoExecutionException("Cannot create Konos arguments file", exception); }
	}

	/** Konos stores per-module metadata below the workspace's .intino/Konos directory. */
	private Path intinoProjectDirectory() {
		Path current = projectDirectory.toPath().toAbsolutePath();
		while (current != null) {
			if (Files.isDirectory(current.resolve(".mvn")) || Files.isDirectory(current.resolve(".intino")) || Files.isRegularFile(current.resolve("project.legio"))) return current;
			current = current.getParent();
		}
		return projectDirectory.toPath().toAbsolutePath();
	}

	private String generationPackage() throws MojoExecutionException {
		String suffix = generationPackage == null || generationPackage.isBlank() ? importedSetting("generationPackage") : generationPackage;
		if (suffix == null || suffix.isBlank()) suffix = "konos";
		if (suffix.contains(".")) return suffix;
		String base = basePackage();
		return suffix.isBlank() ? base : base + "." + suffix;
	}

	private String basePackage() throws MojoExecutionException {
		try (var paths = Files.walk(sourceDirectory.toPath())) {
			var uiModel = paths.filter(path -> path.getFileName().toString().equals("UI.tara") || path.getFileName().toString().equals("UI.konos"))
				.findFirst();
			if (uiModel.isPresent()) {
				Path relativeParent = sourceDirectory.toPath().relativize(uiModel.get().getParent());
				return relativeParent.toString().replace(File.separatorChar, '.');
			}
		} catch (IOException exception) { throw new MojoExecutionException("Cannot determine Konos generation package", exception); }
		return groupId + "." + artifactId.replace('-', '.');
	}

	private String importedSetting(String name) throws MojoExecutionException {
		if (!useLegioSettings) return null;
		Path settings = buildDirectory.toPath().resolve("intino/konos.properties");
		if (!Files.isRegularFile(settings)) return null;
		try (var input = Files.newInputStream(settings)) {
			var properties = new Properties();
			properties.load(input);
			return properties.getProperty(name);
		} catch (IOException exception) { throw new MojoExecutionException("Cannot read imported Konos builder settings", exception); }
	}
}
