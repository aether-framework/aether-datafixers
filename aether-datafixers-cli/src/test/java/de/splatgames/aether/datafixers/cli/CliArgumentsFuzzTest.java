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

package de.splatgames.aether.datafixers.cli;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import de.splatgames.aether.datafixers.cli.testsupport.CliRunner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feeds the command-line tool with random command lines.
 *
 * <p>The command lines are made of the real commands and options, values at their edges, files that exist, are
 * missing or broken, argument files, and random words. Whatever comes in, the tool ends with exit code 0, 1, or,
 * for {@code validate} only, 2. It prints no stack trace without {@code -v}, and its messages name no Java
 * exception class.</p>
 *
 * <p>Every path the tool could write to lies in a folder of this test: options that take a path always get one
 * from there, and random words never start with {@code -} or {@code @} and never name an existing file.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Command line with random arguments")
class CliArgumentsFuzzTest {

    private static final String BOOTSTRAP = "de.splatgames.aether.datafixers.cli.command.MigrateModelTest$ModelFixes";

    private static final List<String> COMMANDS = List.of(
            "migrate", "validate", "info", "help", "--help", "-h", "--version", "-V", "MIGRATE", "migrate");

    private static final List<String> FLAGS = List.of(
            "--backup", "--no-backup", "--backup=false", "--backup=true", "--pretty", "--no-pretty", "--pretty=false",
            "--fail-fast", "--report", "--diagnostics", "-v", "--verbose", "--formats", "--help", "-h", "-vh",
            "--version", "--", "-");

    private static final List<String> NUMBERS = List.of(
            "0", "1", "2", "3", "4", "5", "-1", "2147483647", "2147483648", "-2147483648", "abc", "", "1.5", "+3",
            "0x10", "\u0663", "007", " 3");

    private static final List<String> FIELDS = List.of(
            "dataVersion", "meta.version", "version", "", ".", "a..b", "meta.", ".meta", "name", "a.b.c.d");

    private static final List<String> FORMATS = List.of(
            "json-gson", "json-jackson", "yaml-snakeyaml", "yaml-jackson", "toml-jackson", "xml-jackson", "JSON-GSON",
            "json", "", "yaml");

    private static final List<String> BOOTSTRAPS = List.of(
            BOOTSTRAP, BOOTSTRAP, "java.lang.String", "no.such.Bootstrap", "", "[I",
            "de.splatgames.aether.datafixers.cli.command.MigrateWorkflowTest$MovesName");

    private static final List<String> TYPES = List.of("settings", "settings", "other", "", "Settings");

    @Nullable
    private static Path folder;

    @AfterAll
    static void removeFolder() throws IOException {
        if (folder != null) {
            deleteTree(folder);
        }
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("any command line ends with a documented exit code and a message for people")
    void anyCommandLine(@NotNull final FuzzedDataProvider data) throws IOException {
        final Path files = freshFolder();
        final List<String> line = new ArrayList<>();
        final int count = data.consumeInt(0, 14);
        for (int i = 0; i < count; i++) {
            addToken(data, files, line);
        }

        final CliRunner.Result result = CliRunner.run(line);

        final String where = String.join(" ", line) + "\n" + result.describe();
        assertThat(result.exitCode()).as(where).isIn(0, 1, 2);
        if (result.exitCode() == 2) {
            assertThat(line).as(where).contains("validate");
        }
        if (!line.contains("-v") && !line.contains("--verbose")) {
            assertThat(result.err()).as(where + "\nno stack trace without -v").doesNotContain("\tat ");
        }
        assertThat(result.out() + result.err()).as(where + "\nmessages name no Java exception")
                .doesNotContain("NullPointerException", "ClassCastException", "IndexOutOfBoundsException",
                        "IllegalStateException", "UnsupportedOperationException", "ArithmeticException");
    }

    private static void addToken(@NotNull final FuzzedDataProvider data, @NotNull final Path files,
                                 @NotNull final List<String> line) {
        switch (data.consumeInt(0, 15)) {
            case 0, 1 -> line.add(data.pickValue(COMMANDS));
            case 2 -> line.add(data.pickValue(FLAGS));
            case 3 -> pair(data, line, "--to", "--to=", NUMBERS);
            case 4 -> pair(data, line, "--from", "--from=", NUMBERS);
            case 5 -> pair(data, line, data.pickValue(List.of("-t", "--type")), "--type=", TYPES);
            case 6 -> pair(data, line, "--version-field", "--version-field=", FIELDS);
            case 7 -> pair(data, line, "--format", "--format=", FORMATS);
            case 8 -> pair(data, line, "--bootstrap", "--bootstrap=", BOOTSTRAPS);
            case 9 -> pair(data, line, "--report-format", "--report-format=", List.of("text", "json", "xml", ""));
            case 10 -> pair(data, line, data.pickValue(List.of("-o", "--output", "--report-file")), "--output=",
                    List.of(files.resolve("out").toString(), files.resolve("result.json").toString(),
                            files.resolve("missing/result.json").toString(), files.toString(),
                            files.resolve("a.json").toString()));
            case 11 -> line.add("@" + files.resolve(data.pickValue(List.of("good.args", "empty.args", "missing.args"))));
            case 12 -> line.add(files.resolve(data.pickValue(
                    List.of("a.json", "b.json", "c.yaml", "broken.json", "empty.json", "missing.json", "out"))).toString());
            default -> line.add(word(data.consumeString(12)));
        }
    }

    private static void pair(@NotNull final FuzzedDataProvider data, @NotNull final List<String> line,
                             @NotNull final String option, @NotNull final String attached,
                             @NotNull final List<String> values) {
        final String value = data.pickValue(values);
        if (data.consumeBoolean() && attached.startsWith(option)) {
            line.add(attached + value);
        } else {
            line.add(option);
            line.add(value);
        }
    }

    /** A random word that the tool can only read: no option, no argument file, no existing file. */
    @NotNull
    private static String word(@NotNull final String text) {
        String word = text.isEmpty() ? "w" : text;
        if (word.startsWith("-") || word.startsWith("@")) {
            word = "w" + word;
        }
        try {
            if (Files.exists(Path.of(word))) {
                return "w";
            }
        } catch (final RuntimeException notAPath) {
            return word;
        }
        return word;
    }

    @NotNull
    private static Path freshFolder() throws IOException {
        Path root = folder;
        if (root == null) {
            root = Files.createTempDirectory("cli-arguments");
            folder = root;
        } else {
            deleteTree(root);
            Files.createDirectory(root);
        }
        write(root, "a.json", "{\"dataVersion\":1,\"name\":\"Steve\"}");
        write(root, "b.json", "{\"dataVersion\":4,\"title\":\"Alex\"}");
        write(root, "c.yaml", "dataVersion: 2\ncolour: red\n");
        write(root, "broken.json", "{\"dataVersion\":");
        write(root, "empty.json", "");
        write(root, "good.args", "--bootstrap\n" + BOOTSTRAP + "\n--type\nsettings\n--to\n4\n");
        write(root, "empty.args", "");
        Files.createDirectory(root.resolve("out"));
        return root;
    }

    private static void write(@NotNull final Path root, @NotNull final String name, @NotNull final String content)
            throws IOException {
        Files.writeString(root.resolve(name), content, StandardCharsets.UTF_8);
    }

    private static void deleteTree(@NotNull final Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            for (final Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
