package io.intino.maven;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Keeps development bundles in the directory served by the application. */
final class DevUiOutput {
    private static final String BEGIN = "// BEGIN intino dev output";
    private static final String END = "// END intino dev output";
    private DevUiOutput() { }

    static void configureClients(Path server, Path sources, Path serverOutput) throws IOException {
        if (!Files.isDirectory(sources)) return;
        try (var files = Files.walk(sources)) {
            for (Path source : files.filter(path -> path.toString().endsWith(".tara") || path.toString().endsWith(".konos")).toList()) {
                for (String service : ImportMojo.servicesIn(source))
                    configure(server.resolveSibling(ImportMojo.kebabCase(service)), serverOutput);
            }
        }
    }

    static void configure(Path client, Path serverOutput) throws IOException {
        Path config = client.resolve("webpack.config.js");
        if (!Files.isRegularFile(config)) return;
        String original = Files.readString(config);
        String source = original;
        int begin = source.indexOf(BEGIN);
        if (begin >= 0) {
            int end = source.indexOf(END, begin);
            if (end < 0) throw new IOException("Unclosed Intino development output block in " + config);
            source = source.substring(0, begin) + source.substring(end + END.length());
        }
        Path target = serverOutput.toAbsolutePath().normalize().resolve("www").resolve(client.getFileName());
        String relative = client.toAbsolutePath().normalize().relativize(target).toString().replace('\\', '/');
        source = source.stripTrailing() + "\n\n" + BEGIN + "\n"
            + "if (process.env.npm_lifecycle_event === 'dev') {\n"
            + "    module.exports.output = { ...module.exports.output, path: require('path').resolve(__dirname, "
            + new Gson().toJson(relative) + ") };\n}\n" + END + "\n";
        if (!source.equals(original)) Files.writeString(config, source);
    }
}
