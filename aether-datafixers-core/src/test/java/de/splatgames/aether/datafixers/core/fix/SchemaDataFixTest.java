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
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperation;
import de.splatgames.aether.datafixers.api.diagnostic.RuleApplication;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.testsupport.RecordingContext;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link SchemaDataFix}.
 */
@SuppressWarnings("NullAway") // some tests pass null on purpose
@DisplayName("SchemaDataFix")
class SchemaDataFixTest {

    private static final TypeReference PLAYER = new TypeReference("player");
    private static final DataVersion VERSION_1 = new DataVersion(1);
    private static final DataVersion VERSION_2 = new DataVersion(2);

    private SimpleSchemaRegistry schemaRegistry;

    @BeforeEach
    void setUp() {
        this.schemaRegistry = new SimpleSchemaRegistry();

        SimpleTypeRegistry types1 = new SimpleTypeRegistry();
        types1.register(Type.named(PLAYER.getId(), Type.PASSTHROUGH));
        Schema schemaV1 = new Schema(VERSION_1, types1);
        this.schemaRegistry.register(schemaV1);

        SimpleTypeRegistry types2 = new SimpleTypeRegistry();
        types2.register(Type.named(PLAYER.getId(), Type.PASSTHROUGH));
        Schema schemaV2 = new Schema(VERSION_2, types2);
        this.schemaRegistry.register(schemaV2);

        this.schemaRegistry.freeze();
    }

    @Nested
    @DisplayName("Constructor")
    class Constructor {

        @Test
        @DisplayName("creates fix with valid arguments")
        void createsFixWithValidArguments() {
            SchemaDataFix fix = new TestSchemaDataFix("test_fix", VERSION_1, VERSION_2, schemaRegistry);

            assertThat(fix.name()).isEqualTo("test_fix");
            assertThat(fix.fromVersion()).isEqualTo(VERSION_1);
            assertThat(fix.toVersion()).isEqualTo(VERSION_2);
        }

        @Test
        @DisplayName("rejects null name")
        void rejectsNullName() {
            assertThatThrownBy(() -> new TestSchemaDataFix(null, VERSION_1, VERSION_2, schemaRegistry))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("name");
        }

        @Test
        @DisplayName("rejects null from version")
        void rejectsNullFromVersion() {
            assertThatThrownBy(() -> new TestSchemaDataFix("test", null, VERSION_2, schemaRegistry))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("from");
        }

        @Test
        @DisplayName("rejects null to version")
        void rejectsNullToVersion() {
            assertThatThrownBy(() -> new TestSchemaDataFix("test", VERSION_1, null, schemaRegistry))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("to");
        }

        @Test
        @DisplayName("rejects null schema registry")
        void rejectsNullSchemaRegistry() {
            assertThatThrownBy(() -> new TestSchemaDataFix("test", VERSION_1, VERSION_2, null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("schemas");
        }
    }

    @Nested
    @DisplayName("Accessor methods")
    class AccessorMethods {

        @Test
        @DisplayName("name() returns configured name")
        void nameReturnsConfiguredName() {
            SchemaDataFix fix = new TestSchemaDataFix("my_fix", VERSION_1, VERSION_2, schemaRegistry);
            assertThat(fix.name()).isEqualTo("my_fix");
        }

        @Test
        @DisplayName("fromVersion() returns configured from version")
        void fromVersionReturnsConfiguredFromVersion() {
            SchemaDataFix fix = new TestSchemaDataFix("test", VERSION_1, VERSION_2, schemaRegistry);
            assertThat(fix.fromVersion()).isEqualTo(VERSION_1);
        }

        @Test
        @DisplayName("toVersion() returns configured to version")
        void toVersionReturnsConfiguredToVersion() {
            SchemaDataFix fix = new TestSchemaDataFix("test", VERSION_1, VERSION_2, schemaRegistry);
            assertThat(fix.toVersion()).isEqualTo(VERSION_2);
        }
    }

    @Nested
    @DisplayName("apply()")
    class Apply {

        @Test
        @DisplayName("applies rule to input data")
        void appliesRuleToInputData() {
            SchemaDataFix fix = new TestSchemaDataFix("test_fix", VERSION_1, VERSION_2, schemaRegistry);

            JsonObject inputObj = new JsonObject();
            inputObj.addProperty("name", "Alice");
            Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, inputObj);

            @SuppressWarnings("unchecked")
            Dynamic<Object> objInput = (Dynamic<Object>) (Dynamic<?>) input;

            Dynamic<?> result = fix.apply(PLAYER, objInput, SimpleSystemDataFixerContext.INSTANCE);

            assertThat(result).isNotNull();
        }

        @Test
        @DisplayName("rejects null type")
        void rejectsNullType() {
            SchemaDataFix fix = new TestSchemaDataFix("test_fix", VERSION_1, VERSION_2, schemaRegistry);
            Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, new JsonObject());

            @SuppressWarnings("unchecked")
            Dynamic<Object> objInput = (Dynamic<Object>) (Dynamic<?>) input;

            assertThatThrownBy(() -> fix.apply(null, objInput, SimpleSystemDataFixerContext.INSTANCE))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("type");
        }

        @Test
        @DisplayName("rejects null input")
        void rejectsNullInput() {
            SchemaDataFix fix = new TestSchemaDataFix("test_fix", VERSION_1, VERSION_2, schemaRegistry);

            assertThatThrownBy(() -> fix.apply(PLAYER, null, SimpleSystemDataFixerContext.INSTANCE))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("input");
        }

        @Test
        @DisplayName("rejects null context")
        void rejectsNullContext() {
            SchemaDataFix fix = new TestSchemaDataFix("test_fix", VERSION_1, VERSION_2, schemaRegistry);
            Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, new JsonObject());

            @SuppressWarnings("unchecked")
            Dynamic<Object> objInput = (Dynamic<Object>) (Dynamic<?>) input;

            assertThatThrownBy(() -> fix.apply(PLAYER, objInput, null))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("context");
        }
    }

    private static class TestSchemaDataFix extends SchemaDataFix {

        protected TestSchemaDataFix(
                @NotNull final String name,
                @NotNull final DataVersion from,
                @NotNull final DataVersion to,
                @NotNull final SimpleSchemaRegistry schemas
        ) {
            super(name, from, to, schemas);
        }

        @Override
        protected @NotNull TypeRewriteRule makeRule(
                @NotNull final Schema inputSchema,
                @NotNull final Schema outputSchema
        ) {
            return Rules.noop();
        }
    }

    /**
     * A fix whose rule is given from outside; it records the versions of the schemas it was made with.
     */
    private static final class RuleFix extends SchemaDataFix {
        private final TypeRewriteRule rule;
        private final List<String> schemas = new ArrayList<>();

        private RuleFix(@NotNull final String name, @NotNull final DataVersion from, @NotNull final DataVersion to,
                        @NotNull final SimpleSchemaRegistry registry, @NotNull final TypeRewriteRule rule) {
            super(name, from, to, registry);
            this.rule = rule;
        }

        @Override
        protected @NotNull TypeRewriteRule makeRule(@NotNull final Schema inputSchema,
                                                    @NotNull final Schema outputSchema) {
            this.schemas.add(inputSchema.version().getVersion() + "->" + outputSchema.version().getVersion());
            return this.rule;
        }
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private static Dynamic<Object> data(@NotNull final String json) {
        return (Dynamic<Object>) (Dynamic<?>) new Dynamic<>(GsonOps.INSTANCE,
                JsonParser.parseString(json.replace('\'', '"')));
    }

    @Nested
    @DisplayName("Rules in a migration")
    class RulesInAMigration {

        @Test
        @DisplayName("a rule that does not match leaves the data and reports the documented warning")
        void ruleWithoutMatch() {
            final RuleFix fix = new RuleFix("rename-color-scheme", VERSION_1, VERSION_2,
                    SchemaDataFixTest.this.schemaRegistry, TypeRewriteRule.fail().named("never"));
            final RecordingContext context = new RecordingContext();
            final Dynamic<Object> input = data("{'colorScheme':'dark'}");

            final Dynamic<Object> result = fix.apply(PLAYER, input, context);

            assertThat(result).isSameAs(input);
            assertThat(context.warnings()).containsExactly("Fix 'rename-color-scheme' (1 -> 2) did not change the "
                    + "data of type 'player': its rule did not match: never");
        }

        @Test
        @DisplayName("the warnings of a rule go to the context of the migration")
        void ruleWarningsReachTheContext() {
            final RuleFix fix = new RuleFix("rename", VERSION_1, VERSION_2, SchemaDataFixTest.this.schemaRegistry,
                    Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme"));
            final RecordingContext context = new RecordingContext();

            final Dynamic<Object> result = fix.apply(PLAYER, data("{'colorScheme':'dark','theme':'light'}"),
                    context);

            assertThat(result.value()).hasToString("{\"theme\":\"dark\"}");
            assertThat(context.warnings()).containsExactly("renameField(colorScheme -> theme): 'theme' already had "
                    + "another value, which was replaced and is lost");
        }

        @Test
        @DisplayName("the rule is made with the schemas of both versions, the next lower one for a version without")
        void ruleGetsBothSchemas() {
            final RuleFix fix = new RuleFix("skip", VERSION_2, new DataVersion(7),
                    SchemaDataFixTest.this.schemaRegistry, Rules.noop());

            fix.apply(PLAYER, data("{}"), new RecordingContext());

            assertThat(fix.schemas).containsExactly("2->2");
        }

        @Test
        @DisplayName("a type the input schema does not know ends with the documented message")
        void missingType() {
            final RuleFix fix = new RuleFix("f", VERSION_1, VERSION_2, SchemaDataFixTest.this.schemaRegistry,
                    Rules.noop());

            assertThatThrownBy(() -> fix.apply(new TypeReference("world"), data("{}"), new RecordingContext()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Missing type for reference: TypeReference{id='world'}");
        }

        @Test
        @DisplayName("a version below every schema ends with the documented message")
        void missingSchema() {
            final RuleFix fix = new RuleFix("f", new DataVersion(0), VERSION_1, SchemaDataFixTest.this.schemaRegistry,
                    Rules.noop());

            assertThatThrownBy(() -> fix.apply(PLAYER, data("{}"), new RecordingContext()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("No schema found for version: DataVersion{version=0}");
        }

        @Test
        @DisplayName("a rule that returns no raw data ends with a FixException that names the class")
        void nonDynamicOutput() {
            final TypeRewriteRule wrong = (type, input) -> Optional.of(new Typed<>(Type.STRING, "text"));
            final RuleFix fix = new RuleFix("wrong", VERSION_1, VERSION_2, SchemaDataFixTest.this.schemaRegistry,
                    wrong);

            assertThatThrownBy(() -> fix.apply(PLAYER, data("{}"), new RecordingContext()))
                    .isInstanceOf(FixException.class)
                    .hasMessageStartingWith("Rule produced non-Dynamic output for type 'player' in fix 'wrong': "
                            + "java.lang.String");
        }

        @Test
        @DisplayName("with diagnostics the report records the rule, whether it matched, and its field operations")
        void diagnosticsRecordTheRule() {
            final RuleFix fix = new RuleFix("rename", VERSION_1, VERSION_2, SchemaDataFixTest.this.schemaRegistry,
                    Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme"));
            final DataFixer fixer = new DataFixerBuilder(VERSION_2).addFix(PLAYER, fix).build();
            final DiagnosticContext context = DiagnosticContext.create(DiagnosticOptions.builder()
                    .captureRuleDetails(true).captureFieldDetails(true).build());

            fixer.update(PLAYER, data("{'colorScheme':'dark'}"), VERSION_1, VERSION_2, context);

            final List<RuleApplication> rules = context.getReport().fixExecutions().get(0).ruleApplications();
            assertThat(rules).hasSize(1);
            assertThat(rules.get(0).ruleName()).isEqualTo("renameField(colorScheme -> theme)");
            assertThat(rules.get(0).matched()).isTrue();
            assertThat(rules.get(0).fieldOperations()).containsExactly(FieldOperation.rename("colorScheme", "theme"));
        }
    }
}
