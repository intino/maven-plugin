package io.intino.maven;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class DevUiOutputTest {
    @TempDir Path directory;

    @Test void devAndBuildUseTheServersActualOutput() throws Exception {
        Path client = Files.createDirectories(directory.resolve("client with spaces"));
        Path config = client.resolve("webpack.config.js");
        Files.writeString(config, "module.exports = {output:{path:require('path').resolve(__dirname,'production'),filename:'bundle.js'}};\n");
        Path classes = directory.resolve("custom classes");
        DevUiOutput.configure(client, classes);
        String generated = Files.readString(config);
        DevUiOutput.configure(client, classes);
        assertEquals(generated, Files.readString(config));
        assertFalse(generated.contains(directory.toString()));
        assertFalse(generated.contains("npm_lifecycle_event"));
        assertEquals(classes.resolve("www").resolve(client.getFileName()), PackageMojo.webpackOutputDirectory(client));
        String probe = "const c=require('./webpack.config.js');console.log(JSON.stringify(c.output));";
        for (String mode : new String[]{"dev", "build"}) {
            ProcessBuilder builder = new ProcessBuilder("node", "-e", probe).directory(client.toFile());
            builder.environment().put("npm_lifecycle_event", mode);
            Process process = builder.start();
            String result = new String(process.getInputStream().readAllBytes());
            assertEquals(0, process.waitFor());
            var output = com.google.gson.JsonParser.parseString(result).getAsJsonObject();
            assertEquals(classes.resolve("www").resolve(client.getFileName()).toFile().getCanonicalPath(), output.get("path").getAsString());
            assertEquals("bundle.js", output.get("filename").getAsString());
        }
        DevUiOutput.configure(client, directory.resolve("moved classes"));
        assertFalse(Files.readString(config).contains("custom classes"));
    }

    @Test void everyDeclaredUiClientIsConfiguredAfterGeneration() throws Exception {
        Path server=Files.createDirectories(directory.resolve("server"));
        Path src=Files.createDirectories(server.resolve("src"));
        Files.writeString(src.resolve("UI.tara"),"dsl Konos\nService FirstElements as UI\nService SecondElements as UI\n");
        for(String name:new String[]{"first-elements","second-elements"}) {
            Path client=Files.createDirectories(directory.resolve(name));
            Files.writeString(client.resolve("webpack.config.js"),"module.exports={output:{}};");
        }
        DevUiOutput.configureClients(server,src,server.resolve("target/classes"));
        for(String name:new String[]{"first-elements","second-elements"})
            assertTrue(Files.readString(directory.resolve(name).resolve("webpack.config.js")).contains("../server/target/classes/www/"+name));
    }
}
