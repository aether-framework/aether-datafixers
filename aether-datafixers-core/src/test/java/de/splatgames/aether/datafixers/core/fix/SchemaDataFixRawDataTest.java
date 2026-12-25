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

package de.splatgames.aether.datafixers.core.fix;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.SimpleType;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.diagnostic.DiagnosticContextImpl;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests what a {@link SchemaDataFix} hands to its rules and when it warns about them.
 */
@DisplayName("SchemaDataFix and its rules")
class SchemaDataFixRawDataTest {

    private static final TypeReference PLAYER = new TypeReference("player");
    private static final TypeRewriteRule RENAME = Rules.renameField(GsonOps.INSTANCE, "playerName", "name");

    private record Player(String playerName) {
    }

    private static Stream<Arguments> declarations() {
        final Schema record = new Schema(new DataVersion(1), registry(new SimpleType<>(PLAYER,
                RecordCodecBuilder.<Player>create(instance -> instance
                        .group(Codecs.STRING.fieldOf("playerName").forGetter(Player::playerName))
                        .apply(instance, Player::new)))));
        return Stream.of(
                Arguments.of("remainder", schema(DSL.remainder())),
                Arguments.of("field", schema(DSL.field("playerName", DSL.string()))),
                Arguments.of("optional field", schema(DSL.optionalField("playerName", DSL.string()))),
                Arguments.of("fields", schema(DSL.and(
                        DSL.field("playerName", DSL.string()), DSL.field("level", DSL.intType())))),
                Arguments.of("fields and remainder", schema(DSL.and(
                        DSL.field("playerName", DSL.string()), DSL.remainder()))),
                Arguments.of("list", schema(DSL.list(DSL.string()))),
                Arguments.of("tagged choice", schema(DSL.taggedChoice("kind",
                        Map.of("a", DSL.remainder())))),
                Arguments.of("named passthrough", new Schema(new DataVersion(1),
                        registry(Type.named("player", Type.PASSTHROUGH)))),
                Arguments.of("record", record));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("declarations")
    @DisplayName("Rules run for every declaration, and other data stays as it is")
    void rulesRunForEveryDeclaration(final String name, final Schema schema) {
        final BiFunction<TypeRewriteRule, String, String> run = (rule, json) -> migrate(schema, rule, json).result();

        assertThat(run.apply(RENAME, "{\"playerName\":\"Ada\"}")).isEqualTo("{\"name\":\"Ada\"}");
        // a value of another type, a declared field that is missing, and fields nobody declared
        assertThat(run.apply(RENAME, "{\"playerName\":[1],\"level\":\"high\",\"x\":{\"y\":null}}"))
                .isEqualTo("{\"level\":\"high\",\"x\":{\"y\":null},\"name\":[1]}");
        assertThat(run.apply(RENAME, "{\"x\":1}")).isEqualTo("{\"x\":1}");
        assertThat(run.apply(Rules.noop(), "[1,\"a\"]")).isEqualTo("[1,\"a\"]");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("declarations")
    @DisplayName("Rules can be limited to the migrated type")
    void ifTypeMatches(final String name, final Schema schema) {
        final Outcome outcome = migrate(schema, Rules.ifType(schema.require(PLAYER), RENAME),
                "{\"playerName\":\"Ada\"}");

        assertThat(outcome.result()).isEqualTo("{\"name\":\"Ada\"}");
        assertThat(outcome.warnings()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("declarations")
    @DisplayName("Traversals reach the data itself and nothing inside it")
    void traversalsReachTheRoot(final String name, final Schema schema) {
        final String data = "{\"playerName\":\"Ada\",\"pet\":{\"playerName\":\"Rex\"}}";
        final String renamed = "{\"pet\":{\"playerName\":\"Rex\"},\"name\":\"Ada\"}";

        assertThat(migrate(schema, Rules.everywhere(GsonOps.INSTANCE, RENAME), data).result()).isEqualTo(renamed);
        assertThat(migrate(schema, Rules.topDown(GsonOps.INSTANCE, RENAME), data).result()).isEqualTo(renamed);
        assertThat(migrate(schema, Rules.bottomUp(GsonOps.INSTANCE, RENAME), data).result()).isEqualTo(renamed);
        assertThat(migrate(schema, Rules.all(GsonOps.INSTANCE, RENAME), data).result()).isEqualTo(data);
    }

    @Nested
    @DisplayName("The warning about a rule that does not match")
    class Unmatched {

        private final Schema schema = schema(DSL.remainder());

        @Test
        @DisplayName("is written once, and the data stays unchanged")
        void warnsOnce() {
            final Outcome outcome = migrate(this.schema,
                    Rules.seq(RENAME, Rules.ifType(Type.INT, Rules.noop())), "{\"playerName\":\"Ada\"}");

            assertThat(outcome.result()).isEqualTo("{\"playerName\":\"Ada\"}");
            assertThat(outcome.warnings()).singleElement().asString()
                    .startsWith("Fix 'rename' (1 -> 2) did not change the data of type 'player': its rule did not match")
                    .doesNotContain("{}");
            assertThat(outcome.matchedRules()).isZero();
        }

        @Test
        @DisplayName("is not written if an inner rule was skipped on purpose")
        void silentForAnOptionalRule() {
            final Outcome outcome = migrate(this.schema,
                    Rules.seq(RENAME, Rules.tryOnce(Rules.ifType(Type.INT, Rules.noop()))),
                    "{\"playerName\":\"Ada\"}");

            assertThat(outcome.result()).isEqualTo("{\"name\":\"Ada\"}");
            assertThat(outcome.warnings()).isEmpty();
        }

        @Test
        @DisplayName("is not written if there is nothing to change")
        void silentIfNothingChanges() {
            assertThat(migrate(this.schema, RENAME, "{}").warnings()).isEmpty();
            assertThat(migrate(this.schema, Rules.noop(), "{}").warnings()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Warnings of the rules")
    class RuleMessages {

        @Test
        @DisplayName("stand once in the report if the data has the wrong shape")
        void wrongShapeWarnsOnce() {
            final Outcome outcome = migrate(schema(DSL.remainder()),
                    Rules.groupFields(GsonOps.INSTANCE, "position", "x", "y"), "[1,2]");

            assertThat(outcome.result()).isEqualTo("[1,2]");
            assertThat(outcome.warnings()).singleElement().asString().contains("nothing was changed");
        }

        @Test
        @DisplayName("stand beside the warnings of the fixer, in the order of their origin")
        void besideTheWarningsOfTheFixer() {
            final SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
            schemas.register(schema(DSL.remainder()));
            final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());

            new DataFixerBuilder(new DataVersion(4))
                    .addFix(PLAYER, new RuleFix("overwrite", 1, 2, schemas, RENAME))
                    .addFix(PLAYER, new RuleFix("no match", 3, 4, schemas, Rules.ifType(Type.INT, RENAME)))
                    .build()
                    .update(PLAYER, new Dynamic<>(GsonOps.INSTANCE,
                                    JsonParser.parseString("{\"playerName\":\"Ada\",\"name\":\"Bob\"}")),
                            new DataVersion(1), new DataVersion(4), context);

            assertThat(context.getReport().warnings()).satisfiesExactly(
                    gap -> assertThat(gap).contains("from version 2 to version 3"),
                    lost -> assertThat(lost).contains("'name' already had another value"),
                    unmatched -> assertThat(unmatched).startsWith("Fix 'no match' (3 -> 4)"));
            assertThat(context.warnLogs()).hasSize(3);
        }
    }

    private static final class RuleFix extends SchemaDataFix {

        private final TypeRewriteRule rule;

        private RuleFix(final String name,
                        final int from,
                        final int to,
                        final SimpleSchemaRegistry schemas,
                        final TypeRewriteRule rule) {
            super(name, new DataVersion(from), new DataVersion(to), schemas);
            this.rule = rule;
        }

        @Override
        protected @NotNull TypeRewriteRule makeRule(@NotNull final Schema in, @NotNull final Schema out) {
            return this.rule;
        }
    }

    private record Outcome(String result, List<String> warnings, int matchedRules) {
    }

    private static Outcome migrate(final Schema schema, final TypeRewriteRule rule, final String json) {
        final SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        schemas.register(schema);
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        final Dynamic<JsonElement> result = new DataFixerBuilder(new DataVersion(2))
                .addFix(PLAYER, new RuleFix("rename", 1, 2, schemas, rule)).build()
                .update(PLAYER, new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)),
                        new DataVersion(1), new DataVersion(2), context);
        return new Outcome(result.value().toString(), context.getReport().warnings(),
                context.getReport().fixExecutions().get(0).matchedRuleCount());
    }

    private static TypeRegistry registry(final Type<?> type) {
        final TypeRegistry types = new SimpleTypeRegistry();
        types.register(type);
        return types;
    }

    private static Schema schema(final TypeTemplate template) {
        return new Schema(1, null) {
            @Override
            protected TypeRegistry createTypeRegistry() {
                return new SimpleTypeRegistry();
            }

            @Override
            protected void registerTypes() {
                this.registerType(PLAYER, template);
            }
        };
    }
}
