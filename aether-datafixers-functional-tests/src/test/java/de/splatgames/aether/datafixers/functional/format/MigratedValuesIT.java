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

package de.splatgames.aether.datafixers.functional.format;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for the values of migrated documents: a document shares nothing with another one, and a value that
 * no rule names comes back unchanged.
 */
@DisplayName("Migrated Values IT")
@Tag("integration")
class MigratedValuesIT {

    private static final TypeReference SETTINGS = new TypeReference("settings");

    static Stream<DynamicOps<?>> allOps() {
        return Stream.of(GsonOps.INSTANCE, JacksonJsonOps.INSTANCE, JacksonYamlOps.INSTANCE, JacksonTomlOps.INSTANCE,
                JacksonXmlOps.INSTANCE, SnakeYamlOps.INSTANCE);
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("an object or list that a rule adds is not shared between documents")
    <T> void defaultValueIsNotShared(final DynamicOps<T> ops) {
        final T object = ops.set(ops.emptyMap(), "width", ops.createInt(800));
        final T list = ops.createList(Stream.of(ops.createInt(800)));

        for (final T value : List.of(object, list)) {
            final Dynamic<T> shared = new Dynamic<>(ops, value);
            assertNotShared(ops, Rules.addField(ops, "window", shared));
            assertNotShared(ops, Rules.setField(ops, "window", shared));
            assertNotShared(ops, Rules.addFieldAt(ops, "outer.window", shared));
        }
    }

    private static <T> void assertNotShared(final DynamicOps<T> ops, final TypeRewriteRule rule) {
        final AetherDataFixer fixer = fixer(rule);
        final T document = ops.set(ops.emptyMap(), "outer", ops.emptyMap());
        final T first = migrate(fixer, ops, document);
        final T second = migrate(fixer, ops, document);
        final T expected = ops.convertTo(ops, second);

        change(window(ops, first));

        assertThat(first).isNotEqualTo(expected);
        assertThat(second).isEqualTo(expected);
        assertThat(migrate(fixer, ops, document)).isEqualTo(expected);
    }

    private static <T> T window(final DynamicOps<T> ops, final T document) {
        final T window = ops.get(document, "window");
        return window != null ? window : ops.get(ops.get(document, "outer"), "window");
    }

    @SuppressWarnings("unchecked")
    private static void change(final Object value) {
        if (value instanceof JsonObject object) {
            object.addProperty("width", 1920);
        } else if (value instanceof JsonArray array) {
            array.add(1920);
        } else if (value instanceof ObjectNode object) {
            object.put("width", 1920);
        } else if (value instanceof ArrayNode array) {
            array.add(1920);
        } else if (value instanceof Map) {
            ((Map<String, Object>) value).put("width", 1920);
        } else {
            ((List<Object>) value).add(1920);
        }
    }

    @Test
    @DisplayName("dates, binary values and sets that no rule names come back as they were")
    void untouchedYamlValuesStay() {
        final Yaml yaml = new Yaml();
        final String text = """
                %s: dark
                created: 2024-01-02
                icon: !!binary aGk=
                tags: !!set {a, b}
                nested: {day: 2024-01-02}
                days: [2024-01-02]
                """;
        final SnakeYamlOps ops = SnakeYamlOps.INSTANCE;

        final Object result = migrate(fixer(Rules.renameField(ops, "colorScheme", "theme")), ops,
                SnakeYamlOps.wrap(yaml.load(text.formatted("colorScheme"))));

        assertThat(yaml.<Object>load(yaml.dump(SnakeYamlOps.unwrap(result)))).usingRecursiveComparison()
                .ignoringCollectionOrder().isEqualTo(yaml.load(text.formatted("theme")));
    }

    @Test
    @DisplayName("a field that a rule sets to null is not written to TOML")
    void nullIsNotWrittenToToml() throws Exception {
        final JacksonTomlOps ops = JacksonTomlOps.INSTANCE;
        final JsonNode data = ops.mapper().readTree("nickname = 'Al'\nratio = 1.10");

        final JsonNode result = migrate(
                fixer(Rules.setField(ops, "nickname", new Dynamic<>(ops, ops.empty()))), ops, data);

        assertThat(ops.mapper().writeValueAsString(result)).isEqualToNormalizingNewlines("ratio = 1.10\n");
    }

    @SuppressWarnings("unchecked")
    private static <T> T migrate(final AetherDataFixer fixer, final DynamicOps<T> ops, final T document) {
        return (T) fixer.update(new TaggedDynamic(SETTINGS, new Dynamic<>(ops, document)),
                new DataVersion(1), new DataVersion(2)).value().value();
    }

    private static AetherDataFixer fixer(final TypeRewriteRule rule) {
        return new DataFixerRuntimeFactory().create(new DataVersion(2), new SettingsBootstrap(rule));
    }

    private static final class SettingsBootstrap implements DataFixerBootstrap {

        private final TypeRewriteRule rule;
        private SchemaRegistry schemas;

        private SettingsBootstrap(final TypeRewriteRule rule) {
            this.rule = rule;
        }

        @Override
        public void registerSchemas(@NotNull final SchemaRegistry registry) {
            this.schemas = registry;
            for (int version = 1; version <= 2; version++) {
                registry.register(new Schema(version, null) {
                    @Override
                    protected @NotNull TypeRegistry createTypeRegistry() {
                        return new SimpleTypeRegistry();
                    }

                    @Override
                    protected void registerTypes() {
                        registerType(SETTINGS, DSL.remainder());
                    }
                });
            }
        }

        @Override
        public void registerFixes(@NotNull final FixRegistrar fixes) {
            fixes.register(SETTINGS, new SchemaDataFix("rule", new DataVersion(1), new DataVersion(2), this.schemas) {
                @Override
                protected @NotNull TypeRewriteRule makeRule(@NotNull final Schema in, @NotNull final Schema out) {
                    return SettingsBootstrap.this.rule;
                }
            });
        }
    }
}
