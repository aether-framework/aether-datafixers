/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package de.splatgames.aether.datafixers.cli.docs;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.cli.AetherCli;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Command-line samples of the documentation")
class CommandLineSamplesTest {

    private static final String VERSION_2 = """
            {"fontSize":14,"width":1280,"height":800,"autoSave":"on",\
            "theme":"dark","version":2}""";
    private static final String VERSION_4 = """
            {"fontSize":14,"theme":"dark","version":4}""";

    private final PrintStream originalOut = System.out;
    private final PrintStream originalErr = System.err;
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    @TempDir
    private Path folder;
    private Path options;

    @BeforeEach
    void setUp() throws IOException {
        System.setOut(new PrintStream(this.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(this.err, true, StandardCharsets.UTF_8));
        this.options = write("settings.args", """
                --bootstrap %s
                --type settings
                --version-field version
                --to 4
                """.formatted(SettingsMigrations.class.getName()));
    }

    @AfterEach
    void tearDown() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    @Test
    @DisplayName("the JSON report has the documented shape")
    void jsonReport() throws IOException {
        final Path report = this.folder.resolve("report.json");
        final int exitCode = run("migrate", write("anna.json", VERSION_2),
                "--report", "--report-format", "json", "--report-file", report);

        assertThat(exitCode).isZero();
        assertThat(withoutDurations(Files.readString(report)))
                .isEqualTo(withoutDurations(resource("report.json")));
    }

    @Test
    @DisplayName("the JSON diagnostics have the documented shape")
    void jsonDiagnostics() throws IOException {
        final Path report = this.folder.resolve("diagnostics.json");
        final int exitCode = run("migrate", write("anna.json", VERSION_2),
                "--diagnostics", "--report-format", "json", "--report-file", report);

        assertThat(exitCode).isZero();
        assertThat(withoutDurations(Files.readString(report)))
                .isEqualTo(withoutDurations(resource("diagnostics.json")));
    }

    @Test
    @DisplayName("validate lists old, current, and unreadable files")
    void validateLines() throws IOException {
        final Path anna = write("anna.json", VERSION_2);
        final Path dora = write("dora.json", VERSION_4);
        final Path ben = write("ben.json", "{\"colorScheme\":\"dark\"}");

        assertThat(run("validate", anna, dora, ben)).isEqualTo(1);
        assertThat(this.out.toString(StandardCharsets.UTF_8).lines()).containsExactly(
                "MIGRATE: " + anna + " (v2 -> v4)",
                "OK: " + dora + " (v4)",
                "ERROR: " + ben + " - Version field not found: version",
                "",
                "Summary: 1 up-to-date, 1 need migration, 1 errors");
    }

    @Test
    @DisplayName("validate ends with 2 for old files and with 0 for current ones")
    void validateExitCodes() throws IOException {
        assertThat(run("validate", write("anna.json", VERSION_2))).isEqualTo(2);
        assertThat(run("validate", write("dora.json", VERSION_4))).isZero();
    }

    private int run(final String command, final Object... arguments) {
        final List<String> line = new ArrayList<>(List.of(command, "@" + this.options));
        for (final Object argument : arguments) {
            line.add(argument.toString());
        }
        return new CommandLine(new AetherCli()).execute(line.toArray(String[]::new));
    }

    private Path write(final String name, final String content) throws IOException {
        return Files.writeString(this.folder.resolve(name), content);
    }

    private static JsonElement withoutDurations(final String json) {
        return JsonParser.parseString(json.replaceAll("\"durationMs\": \\d+", "\"durationMs\": 0"));
    }

    private static String resource(final String name) throws IOException {
        try (InputStream stream = CommandLineSamplesTest.class.getResourceAsStream("/docs/cli/" + name)) {
            assertThat(stream).as(name).isNotNull();
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
