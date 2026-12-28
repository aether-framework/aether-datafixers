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

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.cli.AetherCli;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import picocli.CommandLine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@DisplayName("migrate and validate, seen from the command line")
class MigrateWorkflowTest {

    private static final String OLD = "{\"version\":1,\"name\":\"Steve\"}";
    private static final String NEW = "{\"version\":3,\"title\":\"Steve\"}";

    private final PrintStream originalOut = System.out;
    private final PrintStream originalErr = System.err;
    private ByteArrayOutputStream out;
    private ByteArrayOutputStream err;

    @TempDir
    private Path folder;

    @BeforeEach
    void setUp() {
        resetStreams();
    }

    @AfterEach
    void tearDown() {
        System.setOut(this.originalOut);
        System.setErr(this.originalErr);
    }

    // Version field

    @Test
    @DisplayName("the migrated data holds the target version")
    void writesTargetVersion() throws IOException {
        assertThat(migrate(write("a.json", OLD), "--pretty=false")).isZero();
        assertThat(out().strip()).isEqualTo(NEW);
    }

    @Test
    @DisplayName("a nested version field is written as well")
    void writesNestedVersion() throws IOException {
        assertThat(migrate(write("a.json", "{\"meta\":{\"version\":1,\"by\":\"x\"},\"name\":\"Steve\"}"),
                "--pretty=false", "--version-field", "meta.version")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"meta\":{\"version\":3,\"by\":\"x\"},\"title\":\"Steve\"}"));
    }

    @Test
    @DisplayName("a version field that a fix removed comes back")
    void restoresRemovedVersion() throws IOException {
        assertThat(migrateWith(RemovesVersion.class, write("a.json", "{\"meta\":{\"version\":1},\"name\":1}"),
                "--version-field", "meta.version")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"name\":1,\"meta\":{\"version\":3}}"));
    }

    @Test
    @DisplayName("a version stored as text stays text")
    void keepsTextVersion() throws IOException {
        assertThat(migrate(write("a.json", "{\"version\":\"1\",\"name\":\"Steve\"}"), "--pretty=false")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"version\":\"3\",\"title\":\"Steve\"}"));
    }

    @Test
    @DisplayName("--from updates an existing field and never creates one")
    void fromUpdatesButNeverCreates() throws IOException {
        assertThat(migrate(write("a.json", OLD), "--from", "1", "--pretty=false")).isZero();
        assertThat(out().strip()).isEqualTo(NEW);

        resetStreams();
        assertThat(migrate(write("b.json", "{\"name\":\"Steve\"}"), "--from", "1", "--pretty=false")).isZero();
        assertThat(out().strip()).isEqualTo("{\"title\":\"Steve\"}");
    }

    @Test
    @DisplayName("a second run in place changes nothing and makes no backup")
    void secondRunChangesNothing() throws IOException {
        final Path a = write("a.json", OLD);
        final Path b = write("b.json", OLD);
        assertThat(migrate(a, b)).isZero();
        final byte[] first = Files.readAllBytes(a);
        assertThat(backups()).hasSize(2);

        assertThat(migrate(a, b)).isZero();
        assertThat(Files.readAllBytes(a)).isEqualTo(first);
        assertThat(Files.readAllBytes(b)).isEqualTo(first);
        assertThat(backups()).hasSize(2);
        assertThat(err()).contains("Completed: 0 migrated, 2 skipped, 0 errors");
        assertThat(run("validate", MovesName.class, a, b)).isZero();
    }

    @Test
    @DisplayName("--from with a version field that is no valid path is an error, and nothing is written")
    void fromWithInvalidField() throws IOException {
        final Path a = write("a.json", OLD);
        final Path b = write("b.json", OLD);

        assertThat(migrate(a, b, "--from", "1", "--version-field", "meta..version")).isEqualTo(1);

        assertThat(err()).contains("Error processing " + a + ": Invalid field path format: meta..version",
                "Completed: 0 migrated, 0 skipped, 2 errors");
        assertThat(a).hasContent(OLD);
        assertThat(backups()).isEmpty();
    }

    // Backup and pretty

    @ParameterizedTest(name = "\"{0}\" gives {1} backups")
    @CsvSource({"'',2", "--backup,2", "--backup=true,2", "--no-backup,0", "--backup=false,0"})
    void backupOption(@NotNull final String option, final int expected) throws IOException {
        final List<Object> arguments = new ArrayList<>(List.of(write("a.json", OLD), write("b.json", OLD)));
        if (!option.isEmpty()) {
            arguments.add(option);
        }
        assertThat(migrate(arguments.toArray())).isZero();
        assertThat(backups()).hasSize(expected).allSatisfy(backup ->
                assertThat(backup).hasContent(OLD).satisfies(path ->
                        assertThat(path.getFileName().toString()).matches("[ab]\\.json\\.bak\\.\\d{8}T\\d{6}Z")));
        assertThat(json(Files.readString(this.folder.resolve("a.json")))).isEqualTo(json(NEW));
    }

    @ParameterizedTest(name = "\"{0}\" pretty: {1}")
    @CsvSource({"'',true", "--pretty,true", "--pretty=true,true", "--no-pretty,false", "--pretty=false,false"})
    void prettyOption(@NotNull final String option, final boolean pretty) throws IOException {
        final List<Object> arguments = new ArrayList<>(List.of(write("a.json", OLD)));
        if (!option.isEmpty()) {
            arguments.add(option);
        }
        assertThat(migrate(arguments.toArray())).isZero();
        assertThat(out().strip().lines().count() > 1).isEqualTo(pretty);
    }

    // Paths

    @Test
    @DisplayName("bare names, ./x and ../x work for input and output")
    void relativeNames() throws Exception {
        write("a.json", OLD);
        write("b.json", OLD);
        final Path sub = Files.createDirectory(this.folder.resolve("sub"));

        assertThat(migrateInFolder(this.folder, "a.json", "b.json")).isZero();
        assertThat(json(Files.readString(this.folder.resolve("a.json")))).isEqualTo(json(NEW));
        assertThat(backups()).hasSize(2);

        write("a.json", OLD);
        assertThat(migrateInFolder(this.folder, "-o", "out.json", "./a.json")).isZero();
        assertThat(migrateInFolder(this.folder, "-o", "./x..y.json", "a.json")).isZero();
        assertThat(migrateInFolder(sub, "-o", "../up.json", "../a.json")).isZero();
        for (final String name : List.of("out.json", "x..y.json", "up.json")) {
            assertThat(json(Files.readString(this.folder.resolve(name)))).as(name).isEqualTo(json(NEW));
        }
    }

    @Test
    @DisplayName("a directory is no input")
    void directoryIsNoInput() throws IOException {
        final Path dir = Files.createDirectory(this.folder.resolve("dir"));
        assertThat(migrate(dir)).isEqualTo(1);
        assertThat(err()).contains("Error processing " + dir + ": Not a file: " + dir);
        assertThat(run("validate", MovesName.class, dir)).isEqualTo(1);
        assertThat(out()).contains("ERROR: " + dir + " - Not a file: " + dir);
    }

    @Test
    @DisplayName("two inputs with one output file stop the command before anything is written")
    void sameOutputName() throws IOException {
        Files.createDirectories(this.folder.resolve("a"));
        Files.createDirectories(this.folder.resolve("b"));
        final Path target = Files.createDirectories(this.folder.resolve("out"));
        assertThat(migrate("-o", target, write("a/s.json", OLD), write("b/s.json", OLD))).isEqualTo(1);
        assertThat(err()).contains("Several input files would be written to " + target.resolve("s.json"));
        assertThat(target).isEmptyDirectory();
    }

    @Test
    @DisplayName("the same file named twice is not migrated twice in place")
    void sameInputTwice() throws IOException {
        final Path a = write("a.json", OLD);
        assertThat(migrate("--from", "1", a, this.folder.resolve(".").resolve("a.json"))).isEqualTo(1);
        assertThat(err()).contains("Several input files would be written to ");
        assertThat(a).hasContent(OLD);
        assertThat(backups()).isEmpty();
    }

    @Test
    @DisplayName("a missing output directory and a file as output of several inputs are errors")
    void wrongOutput() throws IOException {
        final Path a = write("a.json", OLD);
        final Path missing = this.folder.resolve("nodir");
        assertThat(migrate("-o", missing.resolve("out.json"), a)).isEqualTo(1);
        assertThat(err()).contains("Output directory does not exist: " + missing + System.lineSeparator());

        resetStreams();
        assertThat(migrate("-o", missing, a, write("b.json", OLD))).isEqualTo(1);
        assertThat(err()).containsOnlyOnce(
                "Output must be a directory when multiple input files are specified");
        assertThat(missing).doesNotExist();
    }

    // Skipped files and --fail-fast

    @Test
    @DisplayName("a skipped file goes unchanged to stdout, to a file, and to a directory")
    void skippedFilePassesThrough() throws IOException {
        final String content = "{ \"version\":3,   \"title\":\"Jürgen 日本 🎮\" }\n\n";
        final Path a = write("a.json", content);
        assertThat(migrate(a)).isZero();
        assertThat(out()).isEqualTo(content);

        final Path file = this.folder.resolve("file.json");
        assertThat(migrate("-v", "-o", file, a)).isZero();
        assertThat(Files.readString(file)).isEqualTo(content);
        assertThat(err()).contains("Completed: 0 migrated, 1 skipped, 0 errors");

        final Path dir = Files.createDirectory(this.folder.resolve("dir"));
        assertThat(migrate("-o", dir, a, write("b.json", OLD), "--report")).isZero();
        assertThat(Files.readString(dir.resolve("a.json"))).isEqualTo(content);
        assertThat(err()).contains("Completed: 1 migrated, 1 skipped, 0 errors")
                .containsOnlyOnce("Migration: ");
    }

    @Test
    @DisplayName("a skipped file keeps its byte order mark, a migrated one loses it")
    void byteOrderMark() throws IOException {
        final Path a = write("a.json", "\uFEFF" + NEW);
        assertThat(migrate(a)).isZero();
        assertThat(this.out.toByteArray()).isEqualTo(Files.readAllBytes(a));

        final Path file = this.folder.resolve("file.json");
        assertThat(migrate("-o", file, a)).isZero();
        assertThat(file).hasSameBinaryContentAs(a);

        resetStreams();
        assertThat(migrate(write("b.json", "\uFEFF" + OLD), "--no-pretty")).isZero();
        assertThat(out().strip()).isEqualTo(NEW);
    }

    @Test
    @DisplayName("a skipped file adds nothing to the report")
    void skippedFileHasNoReport() throws IOException {
        final Path report = this.folder.resolve("report.txt");
        assertThat(migrate(write("a.json", NEW), "--report", "--report-file", report)).isZero();
        assertThat(report).doesNotExist();
    }

    @Test
    @DisplayName("--fail-fast stops, but the report and the summary are written")
    void failFastKeepsReport() throws IOException {
        final Path c = write("c.json", OLD);
        assertThat(migrate(write("a.json", OLD), write("b.json", "broken"), c,
                "--fail-fast", "--report", "--diagnostics")).isEqualTo(1);
        assertThat(err()).contains("Migration: a.json", "Diagnostic Report: a.json",
                "Completed: 1 migrated, 0 skipped, 1 errors");
        assertThat(c).hasContent(OLD);
    }

    // Format of the fixes

    @ParameterizedTest
    @CsvSource({"yaml-snakeyaml,SnakeYamlOps", "yaml-jackson,JacksonYamlOps", "toml-jackson,JacksonTomlOps",
            "json-jackson,JacksonJsonOps", "xml-jackson,JacksonXmlOps"})
    void foreignFormat(@NotNull final String format, @NotNull final String ops) throws IOException {
        final String content = switch (format) {
            case "toml-jackson" -> "version = 1\nname = \"Steve\"\n";
            case "json-jackson" -> OLD;
            case "xml-jackson" -> "<p><version>1</version><name>Steve</name></p>";
            default -> "version: 1\nname: Steve\n";
        };
        final Path a = write("a.txt", content);
        final Path b = write("b.txt", content);
        assertThat(migrate("--format", format, a, b)).isEqualTo(1);
        assertThat(err()).contains("Error processing " + a + ": The fixes returned GsonOps data, but --format "
                + format + " needs " + ops + ". Use the format the fixes are written for.");
        assertThat(a).hasContent(content);
        assertThat(filesInFolder()).hasSize(2);
    }

    @Test
    @DisplayName("SnakeYAML fixes work with yaml-snakeyaml")
    void matchingYamlFormat() throws IOException {
        assertThat(migrateWith(MovesYamlName.class, write("a.yml", "version: 1\nname: Steve\n"),
                "--format", "yaml-snakeyaml")).isZero();
        assertThat(out()).contains("title: Steve", "version: 3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"name = \"Steve\"\n", "# no settings yet\n"})
    @DisplayName("a TOML file that a migration leaves without fields can be migrated again")
    void emptyTomlCanBeReadAgain(@NotNull final String content) throws IOException {
        final Path a = write("a.toml", content);
        final Path b = this.folder.resolve("b.toml");
        final Path c = this.folder.resolve("c.toml");

        assertThat(migrateWith(RemovesTomlName.class, a, "-o", b, "--format", "toml-jackson", "--from", "1"))
                .isZero();
        assertThat(b).hasContent("");

        assertThat(migrateWith(RemovesTomlName.class, b, "-o", c, "--format", "toml-jackson", "--from", "1"))
                .isZero();
        assertThat(c).hasContent("");
        assertThat(err()).doesNotContain("Error", "empty");
    }

    // Unknown names

    @ParameterizedTest
    @ValueSource(strings = {"migrate", "validate"})
    void unknownTypeAndVersion(@NotNull final String command) throws IOException {
        final Path a = write("a.json", OLD);
        assertThat(run(command, MovesName.class, a, "--type", "Settings")).isEqualTo(1);
        assertThat(err().lines()).containsSequence("Unknown type: Settings", "Known types: [settings]");

        assertThat(run(command, MovesName.class, a, "--to", "5")).isEqualTo(1);
        assertThat(err()).contains("Unknown target version: 5. The highest registered version is 3.");
        assertThat(out()).isEmpty();

        // No fix of the type is running at version 4
        resetStreams();
        assertThat(run(command, TwoFixes.class, a, "--to", "4")).isEqualTo("migrate".equals(command) ? 0 : 2);
        assertThat(err()).doesNotContain("Error", "lies inside");
    }

    // Target version inside a fix

    @Test
    @DisplayName("a target version inside a fix is an error, nothing is written, and the named versions work")
    void targetInsideFix() throws IOException {
        final Path a = write("a.json", "{\"version\":1,\"a\":0}");
        final Path b = write("b.json", "{\"version\":3,\"b\":0}");
        final Path done = write("done.json", "{\"version\":7,\"c\":0}");

        assertThat(migrateWith(TwoFixes.class, a, b, done, "--to", "6")).isEqualTo(1);
        assertThat(err()).contains(
                "Error processing " + a + ": Version 6 lies inside the fix from 5 to 8. Migrate to 5 or 8 instead.",
                "Error processing " + b + ": Version 6 lies inside the fix from 5 to 8. Migrate to 5 or 8 instead.",
                "Completed: 0 migrated, 1 skipped, 2 errors");
        assertThat(a).hasContent("{\"version\":1,\"a\":0}");
        assertThat(filesInFolder()).hasSize(3);

        assertThat(migrateWith(TwoFixes.class, a, "--to", "2", "--from", "1")).isEqualTo(1);
        assertThat(err()).contains("Version 2 lies inside the fix from 1 to 3. Migrate to 3 instead.");
        assertThat(out()).isEmpty();

        assertThat(migrateWith(TwoFixes.class, a, "--to", "5", "--no-pretty")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"version\":5,\"b\":0}"));
        resetStreams();
        assertThat(migrateWith(TwoFixes.class, a, "--to", "8", "--no-pretty")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"version\":8,\"d\":0}"));
    }

    @Test
    @DisplayName("the named versions are not inside another fix")
    void namedVersionsWork() throws IOException {
        final Path a = write("a.json", "{\"version\":1,\"a\":0}");
        assertThat(migrateWith(OverlappingFixes.class, a, "--to", "4")).isEqualTo(1);
        assertThat(err()).contains("Version 4 lies inside the fix from 1 to 5. Migrate to 7 instead.");
        assertThat(migrateWith(OverlappingFixes.class, a, "--to", "7", "--no-pretty")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"version\":7,\"c\":0}"));
    }

    @Test
    @DisplayName("a file between the versions of a fix is still migrated, because the fix starts before it")
    void fileInsideFix() throws IOException {
        assertThat(migrateWith(TwoFixes.class, write("a.json", "{\"version\":6,\"c\":0}"), "--to", "7")).isZero();
        assertThat(json(out())).isEqualTo(json("{\"version\":7,\"c\":0}"));
    }

    @Test
    @DisplayName("validate reports a target version inside a fix as an error of the file")
    void validateTargetInsideFix() throws IOException {
        final Path a = write("a.json", "{\"version\":1,\"a\":0}");
        final Path done = write("done.json", "{\"version\":7,\"c\":0}");
        assertThat(run("validate", TwoFixes.class, a, done, "--to", "6")).isEqualTo(1);
        assertThat(out()).contains("OK: " + done + " (v7)", "ERROR: " + a
                + " - Version 6 lies inside the fix from 5 to 8. Migrate to 5 or 8 instead.");
    }

    @Test
    @DisplayName("an unknown report format is an error, also without --report")
    void unknownReportFormat() throws IOException {
        assertThat(migrate(write("a.json", OLD), "--report-format", "yaml")).isEqualTo(1);
        assertThat(err().lines()).containsExactly(
                "Unknown report format: yaml", "Available report formats: text, json");
        assertThat(out()).isEmpty();
    }

    @Test
    @DisplayName("a bootstrap without schemas migrates")
    void bootstrapWithoutSchemas() throws IOException {
        assertThat(migrateWith(OnlyFixes.class, write("a.json", OLD), "--pretty=false")).isZero();
        assertThat(out().strip()).isEqualTo(NEW);
    }

    // Data

    @Test
    @DisplayName("null fields and special characters survive")
    void keepsNullAndCharacters() throws IOException {
        final Path a = write("a.json", "{\"version\":1,\"license\":null,\"text\":\"<b>A & B</b> = 'c'\"}");
        assertThat(migrate(a, "--no-pretty")).isZero();
        assertThat(out().strip()).isEqualTo(
                "{\"version\":3,\"license\":null,\"text\":\"<b>A & B</b> = 'c'\"}");
    }

    @Test
    @DisplayName("stdout is UTF-8 even if the platform encoding is not")
    void printsUtf8() throws IOException {
        System.setOut(new PrintStream(this.out, true, StandardCharsets.US_ASCII));
        assertThat(migrate(write("a.json", "{\"version\":1,\"name\":\"Jürgen 日本 🎮\"}"), "--no-pretty")).isZero();
        assertThat(out().strip()).isEqualTo("{\"version\":3,\"title\":\"Jürgen 日本 🎮\"}");
    }

    @Test
    @DisplayName("an output that cannot be written is an error")
    void failingStdout() throws IOException {
        System.setOut(new PrintStream(new OutputStream() {
            @Override
            public void write(final int b) throws IOException {
                throw new IOException("No space left on device");
            }
        }));
        assertThat(migrate(write("a.json", OLD))).isEqualTo(1);
        assertThat(err()).contains("Cannot write to the standard output");
    }

    @ParameterizedTest
    @ValueSource(strings = {"5000000000", "4294967297", "1.9", "1e400", "\"1.0\"", "-1"})
    void inexactVersion(@NotNull final String version) throws IOException {
        final String content = "{\"version\":" + version + ",\"name\":\"Steve\"}";
        final Path a = write("a.json", content);
        final Path b = write("b.json", content);
        assertThat(migrate(a, b)).isEqualTo(1);
        assertThat(run("validate", MovesName.class, a)).isEqualTo(1);
        assertThat(a).hasContent(content);
        if (!version.startsWith("-")) {
            final String kind = version.startsWith("\"") ? "a text of 3 characters" : "a number";
            assertThat(err()).contains("Version field is not a valid integer: version (" + kind + ")")
                    .doesNotContain(version);
        }
    }

    // XML

    @ParameterizedTest
    @ValueSource(strings = {"--pretty", "--no-pretty"})
    void xmlKeepsRoot(@NotNull final String pretty) throws IOException {
        final Path a = write("a.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- saved by the game -->
                <player><version>1</version><name>Steve</name><home id="7"/></player>
                """);
        assertThat(migrateWith(MovesXmlName.class, a, "--format", "xml-jackson", pretty)).isZero();
        assertThat(out().replaceAll("\\s", "")).isEqualTo(
                "<player><version>3</version><home><id>7</id></home><title>Steve</title></player>");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<p><version>1</version><name lang=\"de\">Al</name></p>",
            "<p><version>1</version><note>text <i>x</i> tail</note></p>",
            "<p><version>1</version><list><e k=\"1\">a</e><e k=\"2\">b</e></list></p>"})
    void xmlMixedContent(@NotNull final String content) throws IOException {
        final Path a = write("a.xml", content);
        final Path b = write("b.xml", content);
        assertThat(migrateWith(MovesXmlName.class, a, b, "--format", "xml-jackson")).isEqualTo(1);
        assertThat(err()).contains("An element with both text and attributes or child elements"
                + " cannot be written as XML");
        assertThat(a).hasContent(content);
        assertThat(filesInFolder()).hasSize(2);
    }

    // Replacing files

    @ParameterizedTest
    @CsvSource({"rw-r--r--,--backup", "rw-r--r--,--no-backup", "rw-rw----,--backup", "rw-rw----,--no-backup"})
    void keepsPermissions(@NotNull final String permissions, @NotNull final String backup) throws IOException {
        assumePosix();
        final Path a = write("a.json", OLD);
        final Path b = write("b.json", OLD);
        Files.setPosixFilePermissions(a, PosixFilePermissions.fromString(permissions));
        assertThat(migrate(a, b, backup)).isZero();
        assertThat(json(Files.readString(a))).isEqualTo(json(NEW));
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(a))).isEqualTo(permissions);
    }

    @Test
    @DisplayName("-o replaces an existing file, also the input itself, and leaves no temporary file")
    void outputReplacesFile() throws IOException {
        final Path a = write("a.json", OLD);
        assertThat(migrate("-o", this.folder, a)).isZero();
        assertThat(json(Files.readString(a))).isEqualTo(json(NEW));
        assertThat(filesInFolder()).containsExactly(a);
    }

    @Test
    @DisplayName("-o does not replace a write-protected file")
    void outputKeepsProtectedFile() throws IOException {
        assumePosix();
        final Path target = write("out.json", "keep");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("r--r--r--"));
        assumeTrue(!Files.isWritable(target), "root may write to every file");
        assertThat(migrate("-o", target, write("a.json", OLD))).isEqualTo(1);
        assertThat(target).hasContent("keep");
    }

    @Test
    @DisplayName("-o names the folder if that is not writable")
    void outputInProtectedFolder() throws IOException {
        assumePosix();
        final Path dir = Files.createDirectory(this.folder.resolve("dir"));
        final Path target = write("dir/out.json", "keep");
        final Path a = write("a.json", OLD);
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assumeTrue(!Files.isWritable(dir), "root may write to every folder");
            for (final Path output : List.of(target, dir.resolve("new.json"))) {
                resetStreams();
                assertThat(migrate("-o", output, a)).isEqualTo(1);
                assertThat(err()).contains("Error processing " + a + ": " + output + ": The folder "
                        + dir.toRealPath() + " must be writable, because the new content is first written to a"
                        + " temporary file there");
            }
            assertThat(target).hasContent("keep");
        } finally {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    @DisplayName("-o with a new file leaves nothing behind if writing fails")
    void newOutputIsCompleteOrMissing() throws Exception {
        assumePosix();
        final Path a = write("a.json", "{\"version\":1,\"name\":\"" + "x".repeat(100_000) + "\"}");
        final List<String> line = new ArrayList<>(List.of("sh", "-c", "ulimit -f 64 && exec \"$@\"", "sh",
                Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-XX:-UsePerfData",
                "-cp", System.getProperty("java.class.path"), AetherCli.class.getName()));
        line.addAll(commandLine("migrate", MovesName.class, "-o", this.folder.resolve("out.json"), a));
        final Process process = new ProcessBuilder(line)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();

        assertThat(process.exitValue()).isEqualTo(1);
        assertThat(filesInFolder()).containsExactly(a);
    }

    @Test
    @DisplayName("-o gives a new file the permissions of every new file, and writes through a link")
    void newOutput() throws IOException {
        assumePosix();
        final Path a = write("a.json", OLD);
        final Path out = this.folder.resolve("out.json");
        assertThat(migrate("-o", out, a)).isZero();
        assertThat(Files.getPosixFilePermissions(out)).isEqualTo(Files.getPosixFilePermissions(a));

        final Path link = Files.createSymbolicLink(this.folder.resolve("link.json"), Path.of("behind.json"));
        assertThat(migrate("-o", link, a)).isZero();
        assertThat(link).isSymbolicLink();
        assertThat(json(Files.readString(this.folder.resolve("behind.json")))).isEqualTo(json(NEW));
        assertThat(filesInFolder()).hasSize(4);
    }

    // Messages

    @Test
    @DisplayName("a file that is missing or no text gets a reason")
    void reasons() throws IOException {
        final Path missing = this.folder.resolve("nofile.json");
        assertThat(migrate(missing)).isEqualTo(1);
        assertThat(err()).contains("Error processing " + missing + ": No such file or folder: " + missing);
        assertThat(run("validate", MovesName.class, missing)).isEqualTo(1);
        assertThat(out()).contains("ERROR: " + missing + " - No such file or folder: " + missing);

        final Path report = this.folder.resolve("nodir").resolve("r.txt");
        assertThat(migrate(write("a.json", OLD), "--report", "--report-file", report)).isEqualTo(1);
        assertThat(err()).contains("Error writing report " + report + ": No such file or folder: " + report);

        final Path latin = Files.write(this.folder.resolve("l.json"),
                "{\"version\":1,\"name\":\"Jürgen\"}".getBytes(StandardCharsets.ISO_8859_1));
        assertThat(migrate(latin)).isEqualTo(1);
        assertThat(err()).contains("Error processing " + latin + ": The file is not encoded in UTF-8");
    }

    @Test
    @DisplayName("a file without read permission gets a reason")
    void unreadableFile() throws IOException {
        assumePosix();
        final Path a = write("a.json", OLD);
        Files.setPosixFilePermissions(a, PosixFilePermissions.fromString("-w-------"));
        assumeTrue(!Files.isReadable(a), "root may read every file");
        assertThat(migrate(a)).isEqualTo(1);
        assertThat(err()).contains("Error processing " + a + ": Access denied: " + a);
    }

    // Helpers

    private int migrate(@NotNull final Object... arguments) {
        return migrateWith(MovesName.class, arguments);
    }

    private int migrateWith(@NotNull final Class<? extends DataFixerBootstrap> bootstrap, @NotNull final Object... arguments) {
        return run("migrate", bootstrap, arguments);
    }

    private static int run(@NotNull final String command, @NotNull final Class<? extends DataFixerBootstrap> bootstrap,
                           @NotNull final Object... arguments) {
        return new CommandLine(new AetherCli()).execute(
                commandLine(command, bootstrap, arguments).toArray(String[]::new));
    }

    @NotNull
    private static List<String> commandLine(@NotNull final String command, @NotNull final Class<?> bootstrap,
                                            @NotNull final Object... arguments) {
        final List<String> line = new ArrayList<>(List.of(command, "--bootstrap", bootstrap.getName()));
        final List<String> given = Stream.of(arguments).map(Object::toString).toList();
        if (!given.contains("--type")) {
            line.addAll(List.of("--type", "settings"));
        }
        if (!given.contains("--to")) {
            line.addAll(List.of("--to", "3"));
        }
        if (!given.contains("--version-field")) {
            line.addAll(List.of("--version-field", "version"));
        }
        line.addAll(given);
        return line;
    }

    private static int migrateInFolder(@NotNull final Path directory, @NotNull final String... arguments) throws Exception {
        final List<String> line = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), AetherCli.class.getName()));
        line.addAll(commandLine("migrate", MovesName.class, (Object[]) arguments));
        final Process process = new ProcessBuilder(line).directory(directory.toFile())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        return process.exitValue();
    }

    @NotNull
    private Path write(@NotNull final String name, @NotNull final String content) throws IOException {
        return Files.writeString(this.folder.resolve(name), content);
    }

    @NotNull
    private List<Path> filesInFolder() throws IOException {
        try (Stream<Path> files = Files.list(this.folder)) {
            return files.sorted().toList();
        }
    }

    @NotNull
    private List<Path> backups() throws IOException {
        return filesInFolder().stream().filter(path -> path.toString().contains(".bak.")).toList();
    }

    private static void assumePosix() {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
    }

    @NotNull
    private static JsonElement json(@NotNull final String text) {
        return JsonParser.parseString(text);
    }

    private void resetStreams() {
        this.out = new ByteArrayOutputStream();
        this.err = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(this.err, true, StandardCharsets.UTF_8));
    }

    @NotNull
    private String out() {
        return this.out.toString(StandardCharsets.UTF_8);
    }

    @NotNull
    private String err() {
        return this.err.toString(StandardCharsets.UTF_8);
    }

    /**
     * Versions 1 to 3 of one type, with one rule from version 1 to 2.
     */
    private abstract static class OneRule<T> implements DataFixerBootstrap {

        private final DynamicOps<T> ops;

        OneRule(@NotNull final DynamicOps<T> ops) {
            this.ops = ops;
        }

        @NotNull
        abstract TypeRewriteRule rule(@NotNull final DynamicOps<T> ops);

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            registerAllSchemas(schemas);
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            final SchemaRegistry schemas = new SimpleSchemaRegistry();
            registerAllSchemas(schemas);
            fixes.register(new TypeReference("settings"), new SchemaDataFix(
                    "one-rule", new DataVersion(1), new DataVersion(3), schemas) {
                @Override
                @NotNull
                protected TypeRewriteRule makeRule(@NotNull final Schema input, @NotNull final Schema output) {
                    return rule(OneRule.this.ops);
                }
            });
        }

        private static void registerAllSchemas(@NotNull final SchemaRegistry schemas) {
            for (int version = 1; version <= 3; version++) {
                schemas.register(new SettingsSchema(version));
            }
        }
    }

    /**
     * A schema that accepts everything as settings.
     */
    private static final class SettingsSchema extends Schema {

        SettingsSchema(final int version) {
            super(version, null);
        }

        @Override
        @NotNull
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }

        @Override
        protected void registerTypes() {
            registerType(new TypeReference("settings"), DSL.remainder());
        }
    }

    /**
     * Renames {@code name} to {@code title} in Gson data.
     */
    public static class MovesName extends OneRule<JsonElement> {

        public MovesName() {
            super(GsonOps.INSTANCE);
        }

        @Override
        @NotNull
        TypeRewriteRule rule(@NotNull final DynamicOps<JsonElement> ops) {
            return Rules.renameField(ops, "name", "title");
        }
    }

    /**
     * Like {@link MovesName}, but registers no schemas.
     */
    public static class OnlyFixes extends MovesName {

        public OnlyFixes() {
            // Public for the CLI
        }

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            // None
        }
    }

    /**
     * Fixes from 1 to 3 and from 5 to 8, and one from 3 to 6 for another type.
     */
    public static class TwoFixes implements DataFixerBootstrap {

        public TwoFixes() {
            // Public for the CLI
        }

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            // None
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            final TypeReference settings = new TypeReference("settings");
            fixes.register(settings, QuickFix.renameField(GsonOps.INSTANCE, "a-b", 1, 3, "a", "b"));
            fixes.register(settings, QuickFix.renameField(GsonOps.INSTANCE, "b-d", 5, 8, "b", "d"));
            fixes.register(new TypeReference("other"), QuickFix.renameField(GsonOps.INSTANCE, "x-y", 3, 6, "x", "y"));
        }
    }

    /**
     * Fixes from 1 to 5 and from 3 to 7.
     */
    public static class OverlappingFixes extends TwoFixes {

        public OverlappingFixes() {
            // Public for the CLI
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            final TypeReference settings = new TypeReference("settings");
            fixes.register(settings, QuickFix.renameField(GsonOps.INSTANCE, "a-b", 1, 5, "a", "b"));
            fixes.register(settings, QuickFix.renameField(GsonOps.INSTANCE, "b-c", 3, 7, "b", "c"));
        }
    }

    /**
     * Removes the object that holds the version.
     */
    public static class RemovesVersion extends OneRule<JsonElement> {

        public RemovesVersion() {
            super(GsonOps.INSTANCE);
        }

        @Override
        @NotNull
        TypeRewriteRule rule(@NotNull final DynamicOps<JsonElement> ops) {
            return Rules.removeField(ops, "meta");
        }
    }

    /**
     * Renames {@code name} to {@code title} in SnakeYAML data.
     */
    public static class MovesYamlName extends OneRule<Object> {

        public MovesYamlName() {
            super(SnakeYamlOps.INSTANCE);
        }

        @Override
        @NotNull
        TypeRewriteRule rule(@NotNull final DynamicOps<Object> ops) {
            return Rules.renameField(ops, "name", "title");
        }
    }

    /**
     * Removes {@code name} from TOML data.
     */
    public static class RemovesTomlName extends OneRule<com.fasterxml.jackson.databind.JsonNode> {

        public RemovesTomlName() {
            super(JacksonTomlOps.INSTANCE);
        }

        @Override
        @NotNull
        TypeRewriteRule rule(@NotNull final DynamicOps<com.fasterxml.jackson.databind.JsonNode> ops) {
            return Rules.removeField(ops, "name");
        }
    }

    /**
     * Renames {@code name} to {@code title} in XML data.
     */
    public static class MovesXmlName extends OneRule<com.fasterxml.jackson.databind.JsonNode> {

        public MovesXmlName() {
            super(JacksonXmlOps.INSTANCE);
        }

        @Override
        @NotNull
        TypeRewriteRule rule(@NotNull final DynamicOps<com.fasterxml.jackson.databind.JsonNode> ops) {
            return Rules.renameField(ops, "name", "title");
        }
    }
}
