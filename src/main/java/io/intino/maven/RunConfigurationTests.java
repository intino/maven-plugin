package io.intino.maven;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import org.apache.maven.model.Model;
import org.codehaus.plexus.util.xml.Xpp3Dom;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/** Migrates legacy launch configurations into editable Java main classes. */
final class RunConfigurationTests {
	private static final String STRING = "\"(?:\\\\.|[^\"\\\\])*\"";
	private static final Pattern RUN = Pattern.compile("^RunConfiguration\\s+([A-Za-z0-9_-]+)\\s*$");
	private static final Pattern ARGUMENT = Pattern.compile("Argument\\s*\\(\\s*(" + STRING + ")\\s*,\\s*(" + STRING + ")\\s*\\)");
	private RunConfigurationTests() { }

	static List<Path> create(Model model, String legio, Path module) throws IOException {
		return create(model, legio, module, message -> { });
	}

	static List<Path> create(Model model, String legio, Path module, java.util.function.Consumer<String> warning) throws IOException {
		var configurations = new ArrayList<Configuration>();
		Configuration current = null;
		for (String line : uncomment(legio).split("\\R")) {
			var run = RUN.matcher(line.strip());
			if (run.matches()) { current = new Configuration(run.group(1), new StringBuilder()); configurations.add(current); }
			else if (!line.isBlank() && !Character.isWhitespace(line.charAt(0))) current = null;
			else if (current != null) current.body().append(line).append('\n');
		}
		if (configurations.isEmpty()) return List.of();
		String main = null;
		for (var plugin : model.getBuild() == null ? List.<org.apache.maven.model.Plugin>of() : model.getBuild().getPlugins()) {
			if ("maven-jar-plugin".equals(plugin.getArtifactId())) main = mainClass((Xpp3Dom) plugin.getConfiguration());
			if (main != null) break;
		}
		if (main == null || main.isBlank()) {
			warning.accept("Se omiten los lanzadores MainTest de " + module + ": hay RunConfiguration pero no se ha configurado mainClass en maven-jar-plugin; la importación continúa.");
			return List.of();
		}
		if (!main.matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+"))
			throw new IOException("Cannot generate MainTest launchers: configure archive/manifest/mainClass in maven-jar-plugin");
		String packageName = main.substring(0, main.lastIndexOf('.'));
		String tests = model.getBuild().getTestSourceDirectory();
		if (tests == null) { tests = "test"; model.getBuild().setTestSourceDirectory(tests); }
		Path root = module.resolve(tests).resolve(packageName.replace('.', '/'));
		var created = new ArrayList<Path>(); var names = new HashSet<String>();
		var gson = new GsonBuilder().disableHtmlEscaping().create();
		for (Configuration configuration : configurations) {
			StringBuilder suffix = new StringBuilder();
			for (String part : configuration.name().split("[-_]+")) if (!part.isEmpty()) suffix.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
			String name = "MainTest" + suffix;
			if (!names.add(name)) throw new IOException("RunConfiguration names map to the same Java class: " + name);
			Path target = root.resolve(name + ".java");
			if (Files.exists(target)) continue;
			var arguments = new ArrayList<String>();
			var matcher = ARGUMENT.matcher(configuration.body());
			while (matcher.find()) arguments.add(gson.toJson(JsonParser.parseString(matcher.group(1)).getAsString() + "=" + JsonParser.parseString(matcher.group(2)).getAsString()));
			var vm = Pattern.compile("vmOptions\\s*=\\s*(" + STRING + ")").matcher(configuration.body());
			String options = vm.find() ? "// VM options: " + vm.group(1) + "\n" : "";
			String source = "package " + packageName + ";\n\n" + options
				+ "public final class " + name + " {\n\tpublic static void main(String[] args) throws Exception {\n"
				+ "\t\t" + main + ".main(args.length == 0 ? new String[]{" + String.join(", ", arguments) + "} : args);\n\t}\n}\n";
			Files.createDirectories(root); Files.writeString(target, source, StandardOpenOption.CREATE_NEW); created.add(target);
		}
		return created;
	}

	private record Configuration(String name, StringBuilder body) { }

	private static String mainClass(Xpp3Dom config) {
		if (config == null) return null;
		if ("mainClass".equals(config.getName())) return config.getValue();
		for (var child : config.getChildren()) { String found = mainClass(child); if (found != null) return found; }
		return null;
	}

	private static String uncomment(String text) {
		StringBuilder result = new StringBuilder(); boolean quoted = false; boolean escaped = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (!quoted && c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
				while (i < text.length() && text.charAt(i) != '\n') i++;
				result.append('\n'); continue;
			}
			result.append(c);
			if (c == '"' && !escaped) quoted = !quoted;
			escaped = quoted && c == '\\' && !escaped;
		}
		return result.toString();
	}
}
