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
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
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

    // Backup and pretty

    @ParameterizedTest(name = "\"{0}\" gives {1} backups")
    @CsvSource({"'',2", "--backup,2", "--backup=true,2", "--no-backup,0", "--backup=false,0"})
    void backupOption(final String option, final int expected) throws IOException {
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
    void prettyOption(final String option, final boolean pretty) throws IOException {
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
    void foreignFormat(final String format, final String ops) throws IOException {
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

    // Unknown names

    @ParameterizedTest
    @ValueSource(strings = {"migrate", "validate"})
    void unknownTypeAndVersion(final String command) throws IOException {
        final Path a = write("a.json", OLD);
        assertThat(run(command, MovesName.class, a, "--type", "Settings")).isEqualTo(1);
        assertThat(err().lines()).containsSequence("Unknown type: Settings", "Known types: [settings]");

        assertThat(run(command, MovesName.class, a, "--to", "5")).isEqualTo(1);
        assertThat(err()).contains("Unknown target version: 5. The highest registered version is 3.");
        assertThat(out()).isEmpty();

        assertThat(run(command, MovesName.class, a, "--to", "2")).isEqualTo("migrate".equals(command) ? 0 : 2);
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
    void inexactVersion(final String version) throws IOException {
        final String content = "{\"version\":" + version + ",\"name\":\"Steve\"}";
        final Path a = write("a.json", content);
        final Path b = write("b.json", content);
        assertThat(migrate(a, b)).isEqualTo(1);
        assertThat(run("validate", MovesName.class, a)).isEqualTo(1);
        assertThat(a).hasContent(content);
        if (!version.startsWith("-")) {
            assertThat(err()).contains("Version field is not a valid integer: version (value: " + version + ")");
        }
    }

    // XML

    @ParameterizedTest
    @ValueSource(strings = {"--pretty", "--no-pretty"})
    void xmlKeepsRoot(final String pretty) throws IOException {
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
    void xmlMixedContent(final String content) throws IOException {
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
    void keepsPermissions(final String permissions, final String backup) throws IOException {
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

    // Helpers

    private int migrate(final Object... arguments) {
        return migrateWith(MovesName.class, arguments);
    }

    private int migrateWith(final Class<? extends DataFixerBootstrap> bootstrap, final Object... arguments) {
        return run("migrate", bootstrap, arguments);
    }

    private static int run(final String command, final Class<? extends DataFixerBootstrap> bootstrap,
                           final Object... arguments) {
        return new CommandLine(new AetherCli()).execute(
                commandLine(command, bootstrap, arguments).toArray(String[]::new));
    }

    private static List<String> commandLine(final String command, final Class<?> bootstrap,
                                            final Object... arguments) {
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

    private static int migrateInFolder(final Path directory, final String... arguments) throws Exception {
        final List<String> line = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), AetherCli.class.getName()));
        line.addAll(commandLine("migrate", MovesName.class, (Object[]) arguments));
        final Process process = new ProcessBuilder(line).directory(directory.toFile())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        return process.exitValue();
    }

    private Path write(final String name, final String content) throws IOException {
        return Files.writeString(this.folder.resolve(name), content);
    }

    private List<Path> filesInFolder() throws IOException {
        try (Stream<Path> files = Files.list(this.folder)) {
            return files.sorted().toList();
        }
    }

    private List<Path> backups() throws IOException {
        return filesInFolder().stream().filter(path -> path.toString().contains(".bak.")).toList();
    }

    private static void assumePosix() {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
    }

    private static JsonElement json(final String text) {
        return JsonParser.parseString(text);
    }

    private void resetStreams() {
        this.out = new ByteArrayOutputStream();
        this.err = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(this.err, true, StandardCharsets.UTF_8));
    }

    private String out() {
        return this.out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return this.err.toString(StandardCharsets.UTF_8);
    }

    /**
     * Versions 1 to 3 of one type, with one rule from version 1 to 2.
     */
    private abstract static class OneRule<T> implements DataFixerBootstrap {

        private final DynamicOps<T> ops;

        OneRule(final DynamicOps<T> ops) {
            this.ops = ops;
        }

        abstract TypeRewriteRule rule(DynamicOps<T> ops);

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

        private static void registerAllSchemas(final SchemaRegistry schemas) {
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
        TypeRewriteRule rule(final DynamicOps<JsonElement> ops) {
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
     * Removes the object that holds the version.
     */
    public static class RemovesVersion extends OneRule<JsonElement> {

        public RemovesVersion() {
            super(GsonOps.INSTANCE);
        }

        @Override
        TypeRewriteRule rule(final DynamicOps<JsonElement> ops) {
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
        TypeRewriteRule rule(final DynamicOps<Object> ops) {
            return Rules.renameField(ops, "name", "title");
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
        TypeRewriteRule rule(final DynamicOps<com.fasterxml.jackson.databind.JsonNode> ops) {
            return Rules.renameField(ops, "name", "title");
        }
    }
}
