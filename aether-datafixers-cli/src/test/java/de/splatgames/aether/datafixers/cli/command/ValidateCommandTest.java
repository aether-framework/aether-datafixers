/*
 * Copyright (c) 2025 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.cli.command;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.cli.testsupport.FailingFormatHandler;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.testkit.factory.MockSchemas;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ValidateCommand")
class ValidateCommandTest {

    @TempDir
    Path tempDir;

    private PrintStream originalOut;
    private PrintStream originalErr;
    private ByteArrayOutputStream outContent;
    private ByteArrayOutputStream errContent;

    @BeforeEach
    void setUp() {
        this.originalOut = System.out;
        this.originalErr = System.err;
        this.outContent = new ByteArrayOutputStream();
        this.errContent = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.outContent));
        System.setErr(new PrintStream(this.errContent));
    }

    @AfterEach
    void tearDown() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    @Nested
    @DisplayName("Required options")
    class RequiredOptions {

        @Test
        @DisplayName("requires --type option")
        void requiresTypeOption() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 1}", "test.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isNotEqualTo(0);
        }

        @Test
        @DisplayName("requires --bootstrap option")
        void requiresBootstrapOption() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 1}", "test.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--to", "10");

            assertThat(exitCode).isNotEqualTo(0);
        }

        @Test
        @DisplayName("requires --to option")
        void requiresToOption() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 1}", "test.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName());

            assertThat(exitCode).isNotEqualTo(0);
        }

        @Test
        @DisplayName("requires at least one input file")
        void requiresInputFiles() {
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isNotEqualTo(0);
        }
    }

    @Nested
    @DisplayName("Validation results")
    class ValidationResults {

        @Test
        @DisplayName("returns 0 for up-to-date file")
        void returnsZeroForUpToDate() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 10}", "uptodate.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("OK:");
        }

        @Test
        @DisplayName("returns 0 for file with version higher than target")
        void returnsZeroForHigherVersion() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 15}", "newer.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("OK:");
        }

        @Test
        @DisplayName("returns 2 for file needing migration")
        void returnsTwoForNeedsMigration() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 1}", "old.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(2);
            assertThat(outContent.toString()).contains("MIGRATE:");
        }

        @Test
        @DisplayName("returns 1 for invalid file")
        void returnsOneForInvalidFile() throws IOException {
            final Path file = createTestFile("not valid json", "invalid.txt");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(1);
            assertThat(outContent.toString()).contains("ERROR:");
        }

        @Test
        @DisplayName("returns 1 for file missing version field")
        void returnsOneForMissingVersion() throws IOException {
            final Path file = createTestFile("{\"name\": \"test\"}", "noversion.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(1);
            assertThat(outContent.toString()).contains("ERROR:");
        }
    }

    @Nested
    @DisplayName("Control characters from files and their names")
    class ControlCharacters {

        @Test
        @DisplayName("a file name with control characters is printed with their codes")
        void fileName() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": ", "x\r\u001B[2K\u001B[1AOK: other.json (v2)\n.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(file.toString(), "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(), "--to", "10");

            assertThat(exitCode).isEqualTo(1);
            assertThat(outContent.toString()).startsWith("ERROR: " + tempDir
                            + "/x\\u000D\\u001B[2K\\u001B[1AOK: other.json (v2)\\u000A.json - ")
                    .doesNotContain("\r", "\u001B").containsOnlyOnce("\n\nSummary:");
        }

        @Test
        @DisplayName("a typed format and type with control characters are printed with their codes")
        void typedValues() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 1}", "a.json");

            final int format = new CommandLine(new ValidateCommand()).execute(file.toString(), "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(), "--to", "10", "--format", "js\u001B[2Kon");
            final int type = new CommandLine(new ValidateCommand()).execute(file.toString(), "--type", "t\u001B[2K",
                    "--bootstrap", TestBootstrapForValidate.class.getName(), "--to", "10");

            assertThat(format).isEqualTo(1);
            assertThat(type).isEqualTo(1);
            assertThat(errContent.toString()).contains("Unknown format: js\\u001B[2Kon")
                    .contains("t\\u001B[2K").doesNotContain("\u001B");
        }

        @Test
        @DisplayName("a parser message with control characters from the file is printed with their codes")
        void parserMessage() throws IOException {
            // The key is written with JSON escapes; the parser names the key in its message
            final Path file = createTestFile("{\"dataVersion\": 1, "
                    + "\"x\\r\\u001b[2K\\u001b[1AOK: spoof.json (v2)\\n\": {\"y\":", "spoof.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(file.toString(), "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(), "--to", "10");

            assertThat(exitCode).isEqualTo(1);
            assertThat(outContent.toString()).contains("\\u000D\\u001B[2K\\u001B[1AOK: spoof.json (v2)\\u000A")
                    .doesNotContain("\r", "\u001B").startsWith("ERROR: " + file + " - Failed to parse JSON: ")
                    .containsOnlyOnce("\n\nSummary:");
        }
    }

    @Nested
    @DisplayName("Multiple files")
    class MultipleFiles {

        @Test
        @DisplayName("validates all files and returns summary")
        void validatesAllFiles() throws IOException {
            final Path upToDate = createTestFile("{\"dataVersion\": 10}", "uptodate.json");
            final Path needsMigration = createTestFile("{\"dataVersion\": 1}", "old.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    upToDate.toString(),
                    needsMigration.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(2); // Has files needing migration
            final String output = outContent.toString();
            assertThat(output).contains("Summary:");
            assertThat(output).contains("1 up-to-date");
            assertThat(output).contains("1 need migration");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "out of memory  | Not enough memory to process the file (Java heap space)",
            "stack overflow | The stack of this thread is too small to process the file"})
        @DisplayName("a file that the JVM cannot hold is an error of this file, and the files after it are checked")
        void reportsAnErrorOfTheJvmForItsFileAndGoesOn(@NotNull final String problem, @NotNull final String message)
                throws IOException {
            FailingFormatHandler.register();
            final Path failing = createTestFile("{\"dataVersion\": 1, \"name\": \"" + problem + "\"}", "failing.json");
            final Path old = createTestFile("{\"dataVersion\": 1}", "old.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    failing.toString(),
                    old.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10",
                    "--format", FailingFormatHandler.ID);

            assertThat(exitCode).isEqualTo(1);
            assertThat(outContent.toString()).contains("ERROR: " + failing + " - " + message,
                    "MIGRATE: " + old + " (v1 -> v10)",
                    "Summary: 0 up-to-date, 1 need migration, 1 errors");
        }

        @Test
        @DisplayName("returns 1 when errors occur regardless of valid files")
        void returnsOneOnError() throws IOException {
            final Path valid = createTestFile("{\"dataVersion\": 10}", "valid.json");
            final Path invalid = createTestFile("not json", "invalid.txt");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    valid.toString(),
                    invalid.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Custom version field")
    class CustomVersionField {

        @Test
        @DisplayName("extracts version from custom field path")
        void usesCustomVersionField() throws IOException {
            final Path file = createTestFile("{\"meta\":{\"version\":10}}", "custom.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10",
                    "--version-field", "meta.version");

            assertThat(exitCode).isEqualTo(0);
            assertThat(outContent.toString()).contains("OK:");
        }
    }

    @Nested
    @DisplayName("Format handling")
    class FormatHandling {

        @Test
        @DisplayName("uses json-gson by default")
        void usesGsonByDefault() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 10}", "test.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10");

            assertThat(exitCode).isEqualTo(0);
        }

        @Test
        @DisplayName("accepts json-jackson format")
        void acceptsJacksonFormat() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 10}", "test.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10",
                    "--format", "json-jackson");

            assertThat(exitCode).isEqualTo(0);
        }

        @Test
        @DisplayName("returns error for unknown format")
        void returnsErrorForUnknownFormat() throws IOException {
            final Path file = createTestFile("{\"dataVersion\": 10}", "test.json");
            final CommandLine cmd = new CommandLine(new ValidateCommand());

            final int exitCode = cmd.execute(
                    file.toString(),
                    "--type", "test",
                    "--bootstrap", TestBootstrapForValidate.class.getName(),
                    "--to", "10",
                    "--format", "unknown");

            assertThat(exitCode).isEqualTo(1);
            assertThat(errContent.toString()).contains("Unknown format");
        }
    }

    @Nested
    @DisplayName("Help option")
    class HelpOption {

        @Test
        @DisplayName("displays help with --help")
        void displaysHelp() {
            final CommandLine cmd = new CommandLine(new ValidateCommand());
            cmd.execute("--help");

            final String output = outContent.toString();
            assertThat(output).contains("validate");
            assertThat(output).contains("--type");
            assertThat(output).contains("--bootstrap");
            assertThat(output).contains("--to");
        }
    }

    @NotNull
    private Path createTestFile(@NotNull final String content, @NotNull final String name) throws IOException {
        final Path file = this.tempDir.resolve(name);
        Files.writeString(file, content);
        return file;
    }

    // Test fixture
    public static class TestBootstrapForValidate implements DataFixerBootstrap {
        public TestBootstrapForValidate() {
            // Public no-arg constructor required
        }

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            schemas.register(MockSchemas.minimal(10));
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            // The command only accepts registered types and versions
            fixes.register(new TypeReference("test"), QuickFix.renameField(
                    GsonOps.INSTANCE, "rename", 1, 10, "old", "new"));
        }
    }
}
