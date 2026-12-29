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

import de.splatgames.aether.datafixers.cli.AetherCli;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the command-line tool in a process of its own on YAML files with duplicate keys and checks what it prints. A
 * key of the input never appears on standard error or standard output, whatever the YAML library or its logging does.
 */
@DisplayName("The command-line tool prints no key of a YAML file with duplicate keys")
class DuplicateKeyOutputTest {

    /**
     * A key that occurs twice in the input.
     */
    private static final String KEY = "KEY-TEXT-4711";

    @TempDir
    Path tempDir;

    @ParameterizedTest(name = "{0} duplicate keys")
    @ValueSource(ints = {1, 1_000})
    @DisplayName("migrate writes nothing to standard error and does not print the key")
    void migrate(final int duplicates) throws IOException, InterruptedException {
        final Path in = input(duplicates);

        final Output output = run("migrate", in.toString(), "--type", "player", "--from", "1", "--to", "2",
                "--format", "yaml-snakeyaml", "--bootstrap", MigrateCommandTest.MigrateTestBootstrap.class.getName(),
                "-o", this.tempDir.resolve("out").toString());

        assertThat(output.exitCode).isZero();
        assertThat(output.err).isEmpty();
        assertThat(output.out).doesNotContain(KEY);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"yaml-snakeyaml", "yaml-jackson"})
    @DisplayName("validate does not print the key")
    void validate(final String format) throws IOException, InterruptedException {
        final Path in = input(1_000);

        final Output output = run("validate", in.toString(), "--type", "player", "--to", "2", "--format", format,
                "--bootstrap", MigrateCommandTest.MigrateTestBootstrap.class.getName());

        assertThat(output.out).contains("Summary:").doesNotContain(KEY);
        assertThat(output.err).doesNotContain(KEY);
    }

    /**
     * Writes a YAML file in which the key occurs the given number of times more than once.
     */
    private Path input(final int duplicates) throws IOException {
        final StringBuilder yaml = new StringBuilder("dataVersion: 1\nname: test\n");
        for (int i = 0; i <= duplicates; i++) {
            yaml.append('"').append(KEY).append("\": v").append(i).append('\n');
        }
        return Files.writeString(this.tempDir.resolve("in.yaml"), yaml);
    }

    /**
     * Runs the tool in a new Java process with the class path of the tests.
     */
    private Output run(final String... args) throws IOException, InterruptedException {
        final List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add(AetherCli.class.getName());
        command.addAll(List.of(args));
        final Path out = this.tempDir.resolve("stdout.txt");
        final Path err = this.tempDir.resolve("stderr.txt");
        final Process process = new ProcessBuilder(command).redirectOutput(out.toFile()).redirectError(err.toFile())
                .start();
        assertThat(process.waitFor(120, TimeUnit.SECONDS)).as("the tool ends").isTrue();
        return new Output(process.exitValue(), Files.readString(out, StandardCharsets.UTF_8),
                Files.readString(err, StandardCharsets.UTF_8));
    }

    /**
     * What the tool printed and its exit code.
     */
    private record Output(int exitCode, String out, String err) {
    }
}
