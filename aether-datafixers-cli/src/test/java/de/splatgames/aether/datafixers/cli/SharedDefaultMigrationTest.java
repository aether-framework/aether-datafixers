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

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.cli.command.MigrateCommand;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.testkit.factory.MockSchemas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import picocli.CommandLine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migrations of SnakeYAML data in which a fix puts one default map into many entries: with {@code createMap}, by
 * replacing the entries, or because the input built in Java already shares the map. Each pattern must run as in
 * earlier releases, through the data fixer, the conversions into all formats, the copies of {@link SnakeYamlOps} and
 * the command-line tool.
 */
@DisplayName("Migrations that put one default map into many entries of SnakeYAML data")
class SharedDefaultMigrationTest {

    private static final int ENTRIES = 200_000;

    private static final TypeReference SAVE = new TypeReference("save");

    private static final List<DynamicOps<?>> TARGETS = List.of(GsonOps.INSTANCE, JacksonJsonOps.INSTANCE,
            JacksonYamlOps.INSTANCE, JacksonTomlOps.INSTANCE, JacksonXmlOps.INSTANCE, SnakeYamlOps.INSTANCE);

    @TempDir
    Path tempDir;

    static Stream<Arguments> cases() {
        final List<Arguments> cases = new ArrayList<>();
        for (final char pattern : new char[]{'M', 'R', 'J'}) {
            for (final int fields : new int[]{1, 2, 10}) {
                cases.add(Arguments.of(pattern, fields));
            }
        }
        return cases.stream();
    }

    /**
     * Returns a default map with the given number of fields, built by the ops.
     */
    static Object defaultMap(final DynamicOps<Object> ops, final int fields) {
        return ops.createMap(IntStream.range(0, fields)
                .mapToObj(i -> Pair.of(ops.createString("f" + i), ops.createInt(i))));
    }

    /**
     * Returns the fix that puts the default into every entry, in one of the patterns.
     */
    static DataFix<Object> sharedDefaultFix(final char pattern, final int fields, final int from, final int to) {
        return new DataFix<>() {
            @NotNull
            @Override
            public String name() {
                return "shared-default";
            }

            @NotNull
            @Override
            public DataVersion fromVersion() {
                return new DataVersion(from);
            }

            @NotNull
            @Override
            public DataVersion toVersion() {
                return new DataVersion(to);
            }

            @NotNull
            @Override
            public Dynamic<Object> apply(@NotNull final TypeReference type, @NotNull final Dynamic<Object> input,
                                         @NotNull final DataFixerContext context) {
                final DynamicOps<Object> ops = input.ops();
                final Object pos = defaultMap(ops, fields);
                final Function<Dynamic<Object>, Dynamic<Object>> perEntry = switch (pattern) {
                    case 'M' -> e -> new Dynamic<>(ops, ops.createMap(Stream.of(
                            Pair.of(ops.createString("id"), e.get("id").value()),
                            Pair.of(ops.createString("pos"), pos))));
                    case 'R' -> e -> new Dynamic<>(ops, pos);
                    default -> e -> e;
                };
                return input.update("entries", list -> list.createList(list.asListStream().result().orElseThrow()
                        .map(perEntry))).set("format", input.createString("v2"));
            }
        };
    }

    /**
     * Returns the input: entries with an id, and in the pattern J entries that already share one map built in Java.
     */
    static Object input(final char pattern, final int fields) {
        final Map<String, Object> shared = new LinkedHashMap<>();
        for (int i = 0; i < fields; i++) {
            shared.put("f" + i, i);
        }
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", i);
            if (pattern == 'J') {
                entry.put("pos", shared);
            }
            entries.add(entry);
        }
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("dataVersion", 100);
        root.put("entries", entries);
        return root;
    }

    @ParameterizedTest(name = "pattern {0}, default with {1} fields")
    @MethodSource("cases")
    @DisplayName("run through the data fixer, the conversions into all formats, set, wrap and unwrap")
    @SuppressWarnings("unchecked")
    void library(final char pattern, final int fields) {
        final DynamicOps<Object> ops = SnakeYamlOps.INSTANCE;
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(3))
                .addFix(SAVE, sharedDefaultFix(pattern, fields, 1, 2))
                .addFix(SAVE, bump())
                .build();
        final Object input = input(pattern, fields);

        final Object result = fixer.update(SAVE, new Dynamic<>(ops, input), new DataVersion(1), new DataVersion(3))
                .value();

        final List<Object> entries = (List<Object>) ((Map<String, Object>) result).get("entries");
        assertThat(entries).hasSize(ENTRIES);
        final Map<String, Object> last = (Map<String, Object>) entries.get(ENTRIES - 1);
        final Map<String, Object> pos = pattern == 'R' ? last : (Map<String, Object>) last.get("pos");
        assertThat(pos).containsEntry("f" + (fields - 1), fields - 1);
        for (final DynamicOps<?> target : TARGETS) {
            checkConverted(target, result);
            if (pattern == 'J') {
                checkConverted(target, input);
            }
        }
        assertThat((Map<String, Object>) ops.set(result, "v", ops.createInt(1))).containsKey("v");
        assertThat((Map<String, Object>) SnakeYamlOps.wrap(result)).containsKey("entries");
        assertThat((Map<String, Object>) SnakeYamlOps.unwrap(result)).containsKey("entries");
        assertThat((Map<String, Object>) SnakeYamlOps.wrap(input)).containsKey("entries");
    }

    /**
     * Converts SnakeYAML data into a format and counts the entries.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void checkConverted(final DynamicOps<?> target, final Object value) {
        final Object converted = target.convertTo(SnakeYamlOps.INSTANCE, value);
        final Dynamic<?> dynamic = new Dynamic(target, converted);
        assertThat(dynamic.get("entries").asListStream().result().orElseThrow().count())
                .as("entries converted to %s", target.getClass().getSimpleName())
                .isEqualTo(ENTRIES);
    }

    /**
     * Returns the second fix, which sets a field of the root.
     */
    private static DataFix<Object> bump() {
        return new DataFix<>() {
            @NotNull
            @Override
            public String name() {
                return "bump";
            }

            @NotNull
            @Override
            public DataVersion fromVersion() {
                return new DataVersion(2);
            }

            @NotNull
            @Override
            public DataVersion toVersion() {
                return new DataVersion(3);
            }

            @NotNull
            @Override
            public Dynamic<Object> apply(@NotNull final TypeReference type, @NotNull final Dynamic<Object> input,
                                         @NotNull final DataFixerContext context) {
                return input.set("format", input.createString("v3"));
            }
        };
    }

    @ParameterizedTest(name = "pattern {0}, default with {1} fields")
    @MethodSource("cases")
    @DisplayName("run through the command-line tool, which writes the default once and refers to it in every entry")
    @SuppressWarnings("unchecked")
    void commandLine(final char pattern, final int fields) throws IOException {
        if (pattern == 'J') {
            return; // The tool reads its input from YAML, which shares nothing without aliases
        }
        final StringBuilder yaml = new StringBuilder("dataVersion: 100\nentries:\n");
        for (int i = 0; i < ENTRIES; i++) {
            yaml.append("- id: ").append(i).append('\n');
        }
        final Path in = Files.writeString(this.tempDir.resolve("in.yaml"), yaml);
        final Path out = this.tempDir.resolve("out.yaml");
        SharedDefaultBootstrap.pattern = pattern;
        SharedDefaultBootstrap.fields = fields;

        final int exitCode = new CommandLine(new MigrateCommand()).execute(in.toString(),
                "--type", "save", "--to", "200", "--format", "yaml-snakeyaml",
                "--bootstrap", SharedDefaultBootstrap.class.getName(), "-o", out.toString());

        assertThat(exitCode).isEqualTo(0);
        final String written = Files.readString(out);
        assertThat(written).containsOnlyOnce("&id").contains("*id");
        final LoaderOptions options = new LoaderOptions();
        options.setCodePointLimit(Integer.MAX_VALUE);
        options.setMaxAliasesForCollections(Integer.MAX_VALUE);
        final Map<String, Object> reread = new Yaml(options).load(written);
        final List<Map<String, Object>> entries = (List<Map<String, Object>>) reread.get("entries");
        assertThat(entries).hasSize(ENTRIES);
        final Map<String, Object> last = entries.get(ENTRIES - 1);
        final Map<String, Object> pos = pattern == 'R' ? last : (Map<String, Object>) last.get("pos");
        assertThat(pos).containsEntry("f" + (fields - 1), fields - 1);
        assertThat(reread).isEqualTo(new Yaml(options).load(expectedOutput(pattern, fields)));
    }

    /**
     * Returns the output of earlier releases: the default written in full in every entry, in block style, which reads
     * as the same data. The tool leaves the version field as it is.
     */
    private static String expectedOutput(final char pattern, final int fields) {
        final StringBuilder pos = new StringBuilder();
        final String indent = pattern == 'R' ? "  " : "    ";
        for (int f = 0; f < fields; f++) {
            pos.append(f == 0 && pattern == 'R' ? "- " : indent).append('f').append(f).append(": ").append(f)
                    .append('\n');
        }
        final StringBuilder out = new StringBuilder("dataVersion: 100\nentries:\n");
        for (int i = 0; i < ENTRIES; i++) {
            if (pattern == 'R') {
                out.append(pos);
            } else {
                out.append("- id: ").append(i).append("\n  pos:\n").append(pos);
            }
        }
        return out.append("format: v2\n").toString();
    }

    /**
     * The bootstrap of {@link #commandLine}: one fix from version 100 to 200 in the pattern of the test.
     */
    public static final class SharedDefaultBootstrap implements DataFixerBootstrap {

        /**
         * The pattern of the running test.
         */
        static volatile char pattern = 'M';

        /**
         * The number of fields of the default of the running test.
         */
        static volatile int fields = 2;

        /**
         * Creates the bootstrap.
         */
        public SharedDefaultBootstrap() {
            // Public no-arg constructor required
        }

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry schemas) {
            schemas.register(MockSchemas.minimal(100));
            schemas.register(MockSchemas.minimal(200));
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            fixes.register(SAVE, sharedDefaultFix(pattern, fields, 100, 200));
        }
    }
}
