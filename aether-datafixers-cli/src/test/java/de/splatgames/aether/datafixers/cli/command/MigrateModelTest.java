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
import de.splatgames.aether.datafixers.cli.format.FormatHandler;
import de.splatgames.aether.datafixers.cli.format.FormatRegistry;
import de.splatgames.aether.datafixers.cli.testsupport.CliRunner;
import de.splatgames.aether.datafixers.cli.testsupport.Trees;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs {@code validate} and {@code migrate} on generated folders and compares every file with a model.
 *
 * <p>Each scenario writes up to eight files of one format: data at versions 0 to 6 with the version as number or as
 * text, files without a version, with a version that is no whole number, broken files, empty files and names
 * without a file. It picks how the result is written (in place with or without backup, into a folder, into one
 * file, to standard output) and a few options. The model, written from the pages about the command-line tool,
 * says for every file whether it is migrated, skipped or an error, what its content must be afterwards, and what
 * the command prints and returns. A second run must change nothing.</p>
 *
 * <p>A failure names format and seed. The scenario is rebuilt from them.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("migrate and validate on generated folders, against a model")
class MigrateModelTest {

    private static final int SEEDS_PER_FORMAT = 15;

    private static final String TYPE = "settings";

    private static final int HIGHEST = 4;

    /** The renames of the fixes: from version {@code i + 1} to {@code i + 2}, {@code RENAMES[i][0]} becomes {@code [1]}. */
    private static final String[][] RENAMES = {{"name", "title"}, {"colour", "color"}, {"legacy", "old"}};

    private static final List<String> TEXT = List.of("Steve", "Jürgen 日本 🎮", "a b", "x<y&z", "quote\"", "1.5", "e\u0301");

    private static final List<String> FORMATS = List.of(
            "json-gson", "json-jackson", "yaml-snakeyaml", "yaml-jackson", "toml-jackson", "xml-jackson");

    @TempDir
    private Path root;

    @TestFactory
    @DisplayName("generated scenarios")
    @NotNull
    Stream<DynamicTest> scenarios() {
        return FORMATS.stream().flatMap(format -> LongStream.rangeClosed(1, SEEDS_PER_FORMAT).mapToObj(seed ->
                DynamicTest.dynamicTest(format + ", seed " + seed, () -> runScenario(format, seed))));
    }

    private void runScenario(@NotNull final String format, final long seed) throws IOException {
        final FormatHandler<?> handler = Objects.requireNonNull(FormatRegistry.get(format), format);
        final Scenario scenario = Scenario.generate(handler, seed,
                Files.createDirectories(this.root.resolve(format + "-" + seed)));
        scenario.writeInputs();

        scenario.checkValidate(scenario.inputPaths(), false);
        scenario.checkMigrate();
        scenario.checkSecondRun();
    }

    /**
     * What a generated file is.
     */
    private enum Kind {
        /** Data with a whole version number. */
        GOOD,
        /** Data without the version field. */
        NO_VERSION,
        /** Data whose version is no whole number of the allowed range. */
        BAD_VERSION,
        /** Text the parser refuses. */
        BROKEN,
        /** Empty or blank text. */
        EMPTY,
        /** A name without a file. */
        MISSING
    }

    /**
     * Where the result goes.
     */
    private enum Mode {
        /** Two or more files, replaced where they are. */
        IN_PLACE,
        /** Into an empty folder given with {@code -o}. */
        TO_FOLDER,
        /** One file, into another file given with {@code -o}. */
        TO_FILE,
        /** One file, to standard output. */
        TO_STDOUT
    }

    /**
     * One generated input file and what the model says about it.
     *
     * @param path     where the file is
     * @param kind     what it is
     * @param version  its version, for {@link Kind#GOOD}
     * @param text     its bytes as written, {@code null} for {@link Kind#MISSING}
     * @param raw      its data as a raw tree, for {@link Kind#GOOD}
     */
    private record Input(@NotNull Path path, @NotNull Kind kind, int version, @Nullable String text,
                         @Nullable Map<String, Object> raw) {

        boolean isError(final int target) {
            return this.kind != Kind.GOOD;
        }

        boolean isSkipped(final int target) {
            return this.kind == Kind.GOOD && this.version >= target;
        }
    }

    /**
     * A generated folder, the command line, and the model.
     */
    private static final class Scenario {

        private final FormatHandler<?> handler;
        private final long seed;
        private final Path folder;
        private final SplittableRandom random;
        private final List<Input> inputs = new ArrayList<>();
        private final Mode mode;
        private final int target;
        private final String versionField;
        private final boolean backup;
        private final boolean failFast;
        private final boolean verbose;
        private final boolean pretty;
        private final Path output;

        private Scenario(@NotNull final FormatHandler<?> handler, final long seed, @NotNull final Path folder) {
            this.handler = handler;
            this.seed = seed;
            this.folder = folder;
            this.random = new SplittableRandom(seed * 31 + handler.formatId().hashCode());
            this.mode = Mode.values()[this.random.nextInt(Mode.values().length)];
            this.target = this.random.nextInt(1, HIGHEST + 1);
            this.versionField = this.random.nextInt(3) == 0 ? "meta.version" : "dataVersion";
            this.backup = this.random.nextInt(3) != 0;
            this.failFast = this.random.nextInt(5) == 0;
            this.verbose = this.random.nextInt(4) == 0;
            this.pretty = this.random.nextBoolean();
            this.output = switch (this.mode) {
                case TO_FOLDER -> folder.resolve("out");
                case TO_FILE -> folder.resolve("result." + handler.fileExtensions()[0]);
                default -> folder;
            };
        }

        @NotNull
        static Scenario generate(@NotNull final FormatHandler<?> handler, final long seed,
                                 @NotNull final Path folder) {
            final Scenario scenario = new Scenario(handler, seed, folder);
            final int count = switch (scenario.mode) {
                case IN_PLACE -> scenario.random.nextInt(2, 9);
                case TO_FOLDER -> scenario.random.nextInt(1, 9);
                default -> 1;
            };
            for (int i = 0; i < count; i++) {
                scenario.inputs.add(scenario.input(i));
            }
            return scenario;
        }

        @NotNull
        private Input input(final int index) {
            final Path path = this.folder.resolve("f" + index + "." + this.handler.fileExtensions()[0]);
            final int pick = this.random.nextInt(20);
            final Kind kind = pick < 13 ? Kind.GOOD
                    : pick < 15 ? Kind.NO_VERSION
                    : pick < 17 ? Kind.BAD_VERSION
                    : pick < 18 ? Kind.BROKEN
                    : pick < 19 ? Kind.EMPTY
                    : Kind.MISSING;
            final int version = this.random.nextInt(0, 7);
            return switch (kind) {
                case GOOD, NO_VERSION, BAD_VERSION -> {
                    final Map<String, Object> raw = data(kind, version);
                    yield new Input(path, kind, version, render(raw), raw);
                }
                case BROKEN -> new Input(path, kind, 0, broken(), null);
                case EMPTY -> new Input(path, kind, 0, this.random.nextBoolean() ? "" : " \n\t\n", null);
                case MISSING -> new Input(path, kind, 0, null, null);
            };
        }

        @NotNull
        private Map<String, Object> data(@NotNull final Kind kind, final int version) {
            final boolean xml = isXml();
            final Map<String, Object> data = new LinkedHashMap<>();
            final List<String> keys = new ArrayList<>(List.of("name", "colour", "legacy", "k1", "k2", "k3"));
            final int fields = this.random.nextInt(1, keys.size() + 1);
            for (int i = 0; i < fields; i++) {
                final String key = keys.remove(this.random.nextInt(keys.size()));
                data.put(key, !xml && this.random.nextInt(4) == 0
                        ? (Object) this.random.nextInt(-5, 100)
                        : TEXT.get(this.random.nextInt(TEXT.size())));
            }
            final Object stored = switch (kind) {
                case GOOD -> storedVersion(version);
                case BAD_VERSION -> badVersion();
                default -> null;
            };
            final Map<String, Object> holder;
            if (this.versionField.equals("meta.version")) {
                holder = new LinkedHashMap<>();
                holder.put("by", "editor");
                data.put("meta", holder);
            } else {
                holder = data;
            }
            if (stored != null) {
                holder.put("version".equals(lastPart()) ? "version" : lastPart(), stored);
            }
            return shuffled(data);
        }

        @NotNull
        private Object storedVersion(final int version) {
            if (isXml()) {
                return Integer.toString(version);
            }
            return switch (this.random.nextInt(5)) {
                case 0 -> Integer.toString(version);
                case 1 -> new BigDecimal(version + ".0");
                default -> version;
            };
        }

        @NotNull
        private Object badVersion() {
            final List<Object> choices = isXml()
                    ? List.of("x", "1.4.2", "2.5", "-1", "true", "")
                    : List.of("x", "1.4.2", new BigDecimal("2.5"), -1, true, 3_000_000_000L, "-1", " 2");
            return choices.get(this.random.nextInt(choices.size()));
        }

        @NotNull
        private Map<String, Object> shuffled(@NotNull final Map<String, Object> data) {
            final List<Map.Entry<String, Object>> entries = new ArrayList<>(data.entrySet());
            final Map<String, Object> result = new LinkedHashMap<>();
            while (!entries.isEmpty()) {
                final Map.Entry<String, Object> entry = entries.remove(this.random.nextInt(entries.size()));
                result.put(entry.getKey(), entry.getValue());
            }
            // TOML writes tables after plain values anyway; keep the generated order close to the written one
            return result;
        }

        @NotNull
        private String lastPart() {
            return this.versionField.substring(this.versionField.lastIndexOf('.') + 1);
        }

        private boolean isXml() {
            return this.handler.formatId().equals("xml-jackson");
        }

        @NotNull
        private String render(@NotNull final Map<String, Object> raw) {
            String text = write(this.handler, raw, this.random.nextBoolean());
            if (this.random.nextInt(4) == 0) {
                text = text.replace("\n", "\r\n");
            }
            if (this.random.nextInt(5) == 0) {
                text = "\uFEFF" + text;
            }
            return text;
        }

        @NotNull
        private static <T> String write(@NotNull final FormatHandler<T> handler, @NotNull final Object raw,
                                        final boolean pretty) {
            final T tree = Trees.build(handler.ops(), raw);
            return pretty ? handler.serializePretty(tree) : handler.serialize(tree);
        }

        @NotNull
        private String broken() {
            return switch (this.handler.formatId()) {
                case "json-gson", "json-jackson" -> "{\"dataVersion\": 1, \"name\": ";
                case "toml-jackson" -> "dataVersion = 1\nname = [1, 2\n";
                case "xml-jackson" -> "<settings><dataVersion>1</dataVersion><name>x</settings>";
                default -> "dataVersion: 1\nname: [unclosed\n";
            };
        }

        void writeInputs() throws IOException {
            for (final Input input : this.inputs) {
                if (input.text() != null) {
                    Files.writeString(input.path(), input.text(), StandardCharsets.UTF_8);
                }
            }
            if (this.mode == Mode.TO_FOLDER) {
                Files.createDirectory(this.output);
            }
        }

        @NotNull
        List<Path> inputPaths() {
            return this.inputs.stream().map(Input::path).toList();
        }

        @NotNull
        private List<String> baseLine(@NotNull final String command) {
            return new ArrayList<>(List.of(command, "--bootstrap", ModelFixes.class.getName(), "--type", TYPE,
                    "--to", Integer.toString(this.target), "--version-field", this.versionField,
                    "--format", this.handler.formatId()));
        }

        @NotNull
        private String where() {
            return this.handler.formatId() + ", seed " + this.seed + ", " + this.mode + ", --to " + this.target
                    + ", field " + this.versionField + (this.backup ? "" : ", --no-backup")
                    + (this.failFast ? ", --fail-fast" : "") + (this.verbose ? ", -v" : "")
                    + (this.pretty ? "" : ", --no-pretty") + ", inputs " + this.inputs.stream()
                    .map(input -> input.path().getFileName() + "=" + input.kind()
                            + (input.kind() == Kind.GOOD ? "@" + input.version() : ""))
                    .collect(Collectors.joining(" "));
        }

        void checkValidate(@NotNull final List<Path> paths, final boolean afterMigration) {
            final List<String> line = baseLine("validate");
            paths.forEach(path -> line.add(path.toString()));
            final CliRunner.Result result = CliRunner.run(line);
            final String where = where() + (afterMigration ? ", validate after migrate" : ", validate") + "\n"
                    + result.describe();

            int ok = 0;
            int migrate = 0;
            int errors = 0;
            // A message from a parser can continue on further lines, so look only at the lines with a status
            final List<String> statusLines = result.out().lines().filter(Scenario::startsWithStatus).toList();
            assertThat(statusLines).as(where).hasSameSizeAs(this.inputs);
            for (int i = 0; i < this.inputs.size(); i++) {
                final Input input = this.inputs.get(i);
                final String actual = statusLines.get(i);
                if (input.isError(this.target)) {
                    errors++;
                    assertThat(actual).as(where).startsWith("ERROR: " + input.path() + " - ");
                    continue;
                }
                final int version = afterMigration && reached(input) && !input.isSkipped(this.target)
                        ? this.target : input.version();
                if (version >= this.target) {
                    ok++;
                    assertThat(actual).as(where).isEqualTo("OK: " + input.path() + " (v" + version + ")");
                } else {
                    migrate++;
                    assertThat(actual).as(where).isEqualTo("MIGRATE: " + input.path() + " (v" + version
                            + " -> v" + this.target + ")");
                }
            }
            assertThat(result.out()).as(where).endsWith(System.lineSeparator() + System.lineSeparator()
                    + "Summary: " + ok + " up-to-date, " + migrate + " need migration, " + errors + " errors"
                    + System.lineSeparator());
            assertThat(result.exitCode()).as(where).isEqualTo(errors > 0 ? 1 : migrate > 0 ? 2 : 0);
        }

        private static boolean startsWithStatus(@NotNull final String line) {
            return line.startsWith("OK: ") || line.startsWith("MIGRATE: ") || line.startsWith("ERROR: ");
        }

        @NotNull
        private List<String> migrateLine() {
            final List<String> line = baseLine("migrate");
            if (!this.backup) {
                line.add("--no-backup");
            }
            if (this.failFast) {
                line.add("--fail-fast");
            }
            if (this.verbose) {
                line.add("-v");
            }
            if (!this.pretty) {
                line.add("--no-pretty");
            }
            if (this.mode == Mode.TO_FOLDER || this.mode == Mode.TO_FILE) {
                line.add("-o");
                line.add(this.output.toString());
            }
            this.inputs.forEach(input -> line.add(input.path().toString()));
            return line;
        }

        void checkMigrate() throws IOException {
            final CliRunner.Result result = CliRunner.run(migrateLine());
            final String where = where() + ", migrate\n" + result.describe();

            int migrated = 0;
            int skipped = 0;
            int errors = 0;
            boolean stopped = false;
            for (final Input input : this.inputs) {
                if (stopped) {
                    checkUntouched(input, where);
                    assertThat(result.err()).as(where).doesNotContain(input.path() + ":");
                    continue;
                }
                if (input.isError(this.target)) {
                    errors++;
                    checkError(input, result, where);
                    stopped = this.failFast;
                } else if (input.isSkipped(this.target)) {
                    skipped++;
                    checkSkipped(input, result, where);
                } else {
                    migrated++;
                    checkMigrated(input, result, where);
                }
            }
            if (this.inputs.size() > 1 || this.verbose) {
                assertThat(result.err()).as(where).contains("Completed: " + migrated + " migrated, " + skipped
                        + " skipped, " + errors + " errors");
            } else {
                assertThat(result.err()).as(where).doesNotContain("Completed:");
            }
            if (!this.verbose) {
                assertThat(result.err()).as(where).doesNotContain("\tat ");
            }
            assertThat(result.exitCode()).as(where).isEqualTo(errors > 0 ? 1 : 0);
            if (this.mode == Mode.TO_STDOUT && errors > 0) {
                assertThat(result.out()).as(where).isEmpty();
            }
            if (this.mode == Mode.TO_FOLDER) {
                try (Stream<Path> written = Files.list(this.output)) {
                    assertThat(written.map(path -> path.getFileName().toString()).sorted().toList()).as(where)
                            .isEqualTo(this.inputs.stream()
                                    .takeWhile(input -> true)
                                    .filter(input -> !input.isError(this.target) && reached(input))
                                    .map(input -> input.path().getFileName().toString()).sorted().toList());
                }
            }
            assertThat(leftovers()).as(where + "\nno temporary file is left").isEmpty();
        }

        /** Whether the run got to this input, with {@code --fail-fast} perhaps not. */
        private boolean reached(@NotNull final Input input) {
            if (!this.failFast) {
                return true;
            }
            for (final Input before : this.inputs) {
                if (before == input) {
                    return true;
                }
                if (before.isError(this.target)) {
                    return false;
                }
            }
            return true;
        }

        private void checkError(@NotNull final Input input, @NotNull final CliRunner.Result result,
                                @NotNull final String where) throws IOException {
            final String prefix = "Error processing " + input.path() + ": ";
            assertThat(result.err()).as(where).contains(prefix);
            final String message = result.err().substring(result.err().indexOf(prefix) + prefix.length())
                    .lines().findFirst().orElse("");
            assertThat(message).as(where + "\nthe message is meant for people")
                    .isNotBlank().doesNotStartWith("java.").isNotEqualTo("null");
            final String expected = switch (input.kind()) {
                case NO_VERSION -> "Version field not found: " + this.versionField;
                case MISSING -> "No such file or folder: " + input.path();
                case EMPTY -> "Cannot parse empty or whitespace-only content";
                case BAD_VERSION -> "";
                default -> "";
            };
            assertThat(message).as(where).startsWith(expected);
            checkUntouched(input, where);
        }

        private void checkSkipped(@NotNull final Input input, @NotNull final CliRunner.Result result,
                                  @NotNull final String where) throws IOException {
            final String text = Objects.requireNonNull(input.text());
            switch (this.mode) {
                case IN_PLACE -> checkUntouched(input, where);
                case TO_FOLDER -> assertThat(Files.readString(this.output.resolve(input.path().getFileName())))
                        .as(where + "\na skipped file goes unchanged to the folder").isEqualTo(text);
                case TO_FILE -> assertThat(Files.readString(this.output))
                        .as(where + "\na skipped file goes unchanged to the file").isEqualTo(text);
                case TO_STDOUT -> assertThat(result.out())
                        .as(where + "\na skipped file goes unchanged to standard output").isEqualTo(text);
            }
            if (this.mode != Mode.IN_PLACE) {
                checkUntouched(input, where);
            }
            assertThat(backups(input)).as(where + "\nno backup of a skipped file").isEmpty();
        }

        private void checkMigrated(@NotNull final Input input, @NotNull final CliRunner.Result result,
                                   @NotNull final String where) throws IOException {
            final String written = switch (this.mode) {
                case IN_PLACE -> Files.readString(input.path());
                case TO_FOLDER -> Files.readString(this.output.resolve(input.path().getFileName()));
                case TO_FILE -> Files.readString(this.output);
                case TO_STDOUT -> result.out();
            };
            final String what = where + "\nmigrated " + input.path().getFileName() + ":\n" + written;
            assertThat(written).as(what + "\na migrated file has no byte order mark").doesNotStartWith("\uFEFF");
            if (this.mode == Mode.TO_STDOUT) {
                assertThat(written).as(what).endsWith(System.lineSeparator());
            }
            assertThat(canonical(this.handler, written)).as(what).isEqualTo(expected(input));
            if (this.mode == Mode.IN_PLACE) {
                final List<Path> backups = backups(input);
                if (this.backup) {
                    assertThat(backups).as(what + "\none backup with the old bytes").hasSize(1);
                    assertThat(Files.readString(backups.get(0))).as(what).isEqualTo(input.text());
                } else {
                    assertThat(backups).as(what + "\nno backup with --no-backup").isEmpty();
                }
            } else {
                checkUntouched(input, where);
                assertThat(backups(input)).as(what + "\nno backup when the input stays").isEmpty();
            }
        }

        /** What the model says a migrated file holds. */
        @NotNull
        private Object expected(@NotNull final Input input) {
            final Map<String, Object> data = new LinkedHashMap<>(Objects.requireNonNull(input.raw()));
            for (int step = input.version(); step < this.target; step++) {
                if (step >= 1 && step <= RENAMES.length) {
                    final String[] rename = RENAMES[step - 1];
                    if (data.containsKey(rename[0])) {
                        data.put(rename[1], data.remove(rename[0]));
                    }
                }
            }
            // The version field gets the target, as text if it was text
            final Map<String, Object> holder;
            if (this.versionField.equals("meta.version")) {
                holder = new LinkedHashMap<>(castMap(data.get("meta")));
                data.put("meta", holder);
            } else {
                holder = data;
            }
            final Object old = holder.get(lastPart());
            holder.put(lastPart(), old instanceof String ? (Object) Integer.toString(this.target) : this.target);
            return canonicalRaw(this.handler, data);
        }

        @SuppressWarnings("unchecked")
        @NotNull
        private static Map<String, Object> castMap(@Nullable final Object value) {
            return (Map<String, Object>) Objects.requireNonNull(value);
        }

        /** The canonical form of a raw tree as the format holds it, so XML's text matches. */
        @NotNull
        private static <T> Object canonicalRaw(@NotNull final FormatHandler<T> handler, @NotNull final Object raw) {
            return Trees.canonical(handler.ops(), handler.parse(handler.serialize(Trees.build(handler.ops(), raw))));
        }

        @NotNull
        private static <T> Object canonical(@NotNull final FormatHandler<T> handler, @NotNull final String text) {
            return Trees.canonical(handler.ops(), handler.parse(text.startsWith("\uFEFF") ? text.substring(1) : text));
        }

        private void checkUntouched(@NotNull final Input input, @NotNull final String where) throws IOException {
            if (input.text() == null) {
                assertThat(input.path()).as(where).doesNotExist();
                return;
            }
            assertThat(Files.readString(input.path())).as(where + "\n" + input.path().getFileName()
                    + " stays as it was").isEqualTo(input.text());
        }

        @NotNull
        private List<Path> backups(@NotNull final Input input) throws IOException {
            final String prefix = input.path().getFileName() + ".bak.";
            try (Stream<Path> files = Files.list(this.folder)) {
                return files.filter(path -> path.getFileName().toString().startsWith(prefix)).sorted().toList();
            }
        }

        @NotNull
        private List<Path> leftovers() throws IOException {
            try (Stream<Path> files = Files.walk(this.folder)) {
                return files.filter(path -> path.getFileName().toString().endsWith(".tmp")).toList();
            }
        }

        void checkSecondRun() throws IOException {
            final Map<Path, String> before = snapshot();
            final List<Path> again;
            if (this.mode == Mode.IN_PLACE) {
                final CliRunner.Result result = CliRunner.run(migrateLine());
                final String where = where() + ", second run\n" + result.describe();
                final long errors = this.inputs.stream().filter(input -> input.isError(this.target)).count();
                final long reachedErrors = this.failFast ? Math.min(errors, 1) : errors;
                assertThat(snapshot()).as(where + "\na second run changes no file").isEqualTo(before);
                if (!this.failFast || errors == 0) {
                    assertThat(result.err()).as(where).contains("Completed: 0 migrated, "
                            + (this.inputs.size() - errors) + " skipped, " + reachedErrors + " errors");
                }
                assertThat(result.exitCode()).as(where).isEqualTo(errors > 0 ? 1 : 0);
                again = inputPaths();
                checkValidate(again, true);
            } else if (this.mode == Mode.TO_FOLDER) {
                try (Stream<Path> files = Files.list(this.output)) {
                    again = files.sorted().toList();
                }
                if (!again.isEmpty()) {
                    final List<String> line = baseLine("validate");
                    again.forEach(path -> line.add(path.toString()));
                    final CliRunner.Result result = CliRunner.run(line);
                    final String where = where() + ", validate of the results\n" + result.describe();
                    assertThat(result.exitCode()).as(where).isZero();
                    assertThat(result.out()).as(where).contains("Summary: " + again.size()
                            + " up-to-date, 0 need migration, 0 errors");
                }
            }
        }

        @NotNull
        private Map<Path, String> snapshot() throws IOException {
            try (Stream<Path> files = Files.walk(this.folder)) {
                final Map<Path, String> content = new LinkedHashMap<>();
                for (final Path path : files.filter(Files::isRegularFile).sorted().toList()) {
                    content.put(path, Files.readString(path));
                }
                return content;
            }
        }
    }

    /**
     * Three renames from version 1 to 4, for data of any format.
     */
    public static final class ModelFixes implements DataFixerBootstrap {

        /**
         * Creates the bootstrap; the command-line tool needs a public constructor without parameters.
         */
        public ModelFixes() {
            // Public for the CLI
        }

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            // None: the fixes are enough
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            final TypeReference settings = new TypeReference(TYPE);
            for (int i = 0; i < RENAMES.length; i++) {
                fixes.register(settings, QuickFix.renameField(de.splatgames.aether.datafixers.codec.json.gson
                        .GsonOps.INSTANCE, "rename-" + RENAMES[i][0], i + 1, i + 2, RENAMES[i][0], RENAMES[i][1]));
            }
        }
    }
}
