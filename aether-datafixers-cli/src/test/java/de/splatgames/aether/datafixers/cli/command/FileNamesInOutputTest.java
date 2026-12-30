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

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the commands print the names of files with their control characters neutralized, so that a file name
 * cannot move the cursor, erase lines or start lines of its own on a terminal or in a log.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("File names in the output of the commands")
class FileNamesInOutputTest {

    /**
     * A file name with a carriage return, escape sequences that erase the line and move up, a line break and DEL.
     */
    private static final String NAME = "x\r\u001b[2K\u001b[1AOK: other.json (v2)\n\u007f.json";

    /**
     * {@link #NAME} as the commands print it.
     */
    private static final String PRINTED = "x\\u000D\\u001B[2K\\u001B[1AOK: other.json (v2)\\u000A\\u007F.json";

    @TempDir
    Path dir;

    private PrintStream originalOut;
    private PrintStream originalErr;
    private ByteArrayOutputStream out;
    private ByteArrayOutputStream err;

    @BeforeEach
    void captureOutput() {
        this.originalOut = System.out;
        this.originalErr = System.err;
        this.out = new ByteArrayOutputStream();
        this.err = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(this.err, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreOutput() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    @NotNull
    private String out() {
        return this.out.toString(StandardCharsets.UTF_8);
    }

    @NotNull
    private String err() {
        return this.err.toString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("validate prints the name of a file that is up to date neutralized, with exit code 0")
    void validateUpToDate() throws IOException {
        final Path file = Files.writeString(this.dir.resolve(NAME), "{\"dataVersion\": 10}");

        final int exitCode = new CommandLine(new ValidateCommand()).execute(file.toString(),
                "--type", "test", "--bootstrap", ValidateCommandTest.TestBootstrapForValidate.class.getName(),
                "--to", "10");

        assertThat(exitCode).isZero();
        assertThat(out()).contains("OK: " + this.dir + "/" + PRINTED + " (v10)\n")
                .doesNotContain("\r", "\u001b", "\u007f");
    }

    @Test
    @DisplayName("validate prints the name of a missing file neutralized, also inside the error, with exit code 1")
    void validateMissingFile() {
        final Path file = this.dir.resolve(NAME);

        final int exitCode = new CommandLine(new ValidateCommand()).execute(file.toString(),
                "--type", "test", "--bootstrap", ValidateCommandTest.TestBootstrapForValidate.class.getName(),
                "--to", "10");

        assertThat(exitCode).isEqualTo(1);
        assertThat(out()).contains("ERROR: " + this.dir + "/" + PRINTED + " - " + this.dir + "/" + PRINTED + "\n")
                .doesNotContain("\r", "\u001b", "\u007f");
    }

    @Test
    @DisplayName("migrate prints the name of a missing file neutralized, also in the stack trace of --verbose")
    void migrateMissingFile() {
        final Path file = this.dir.resolve(NAME);

        final int exitCode = new CommandLine(new MigrateCommand()).execute(file.toString(), this.dir.resolve(NAME
                + "2").toString(), "--type", "player", "--to", "2", "--verbose",
                "--bootstrap", MigrateCommandTest.MigrateTestBootstrap.class.getName());

        assertThat(exitCode).isEqualTo(1);
        assertThat(err()).contains("Error processing " + this.dir + "/" + PRINTED + ": " + this.dir + "/" + PRINTED
                        + "\n")
                .contains("java.nio.file.NoSuchFileException: " + this.dir + "/" + PRINTED + "\n")
                .doesNotContain("\r", "\u001b", "\u007f");
    }

    @Test
    @DisplayName("migrate --verbose --report prints the name of a migrated file neutralized")
    void migrateVerboseReport() throws IOException {
        final Path file = Files.writeString(this.dir.resolve(NAME), "{\"dataVersion\": 1, \"name\": \"a\"}");
        final Path output = Files.createDirectory(this.dir.resolve("out"));

        final int exitCode = new CommandLine(new MigrateCommand()).execute(file.toString(),
                "--type", "player", "--to", "2", "--verbose", "--report", "--output", output.toString(),
                "--bootstrap", MigrateCommandTest.MigrateTestBootstrap.class.getName());

        assertThat(exitCode).isZero();
        assertThat(err()).contains("Migrated: " + this.dir + "/" + PRINTED + " (v1 -> v2 in ")
                .contains("Migration: " + PRINTED + " [player] v1 -> v2 (")
                .doesNotContain("\r", "\u001b", "\u007f");
    }
}
