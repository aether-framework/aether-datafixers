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

package de.splatgames.aether.datafixers.core.diagnostic;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.FieldOperation;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.rewrite.RuleWarnings;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks what a migration report says about the rules of a fix.
 */
@DisplayName("Rules in a migration report")
class RuleReportTest {

    private static final TypeReference SETTINGS = new TypeReference("settings");
    private static final DataVersion V1 = new DataVersion(1);
    private static final DataVersion V2 = new DataVersion(2);
    private static final GsonOps OPS = GsonOps.INSTANCE;

    private static Dynamic<JsonElement> json(final String text) {
        return new Dynamic<>(OPS, JsonParser.parseString(text));
    }

    private static SchemaDataFix fixWith(final TypeRewriteRule rule) {
        final SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        for (final DataVersion version : new DataVersion[]{V1, V2}) {
            final SimpleTypeRegistry types = new SimpleTypeRegistry();
            types.register(Type.named(SETTINGS.getId(), Type.PASSTHROUGH));
            schemas.register(new Schema(version, types));
        }
        return new SchemaDataFix("fix", V1, V2, schemas) {
            @Override
            protected @NotNull TypeRewriteRule makeRule(@NotNull final Schema inputSchema,
                                                        @NotNull final Schema outputSchema) {
                return rule;
            }
        };
    }

    private static JsonElement migrate(final DataFix<?> fix, final String input, final DataFixerContext context) {
        return new DataFixerBuilder(V2).addFix(SETTINGS, fix).build()
                .update(SETTINGS, json(input), V1, V2, context).value();
    }

    @Test
    @DisplayName("lists the field operations of a named sequence")
    void namedSequence() {
        final DiagnosticContext context = DiagnosticContext.create();

        migrate(fixWith(Rules.seq(Rules.renameField(OPS, "a", "b"), Rules.removeField(OPS, "c")).named("x")),
                "{\"a\":1}", context);

        final var rule = context.getReport().fixExecutions().get(0).ruleApplications().get(0);
        assertThat(rule.ruleName()).isEqualTo("x");
        assertThat(rule.fieldOperations())
                .containsExactly(FieldOperation.rename("a", "b"), FieldOperation.remove("c"));
    }

    @Test
    @DisplayName("has a warning if a rename replaces a value")
    void replacedValue() {
        final DiagnosticContext context = DiagnosticContext.create();

        final JsonElement result = migrate(fixWith(Rules.renameField(OPS, "a", "b")), "{\"a\":1,\"b\":2}", context);

        assertThat(result).isEqualTo(JsonParser.parseString("{\"b\":1}"));
        assertThat(context.getReport().warnings())
                .containsExactly("renameField(a -> b): 'b' already had another value, which was replaced and is lost");
    }

    @Test
    @DisplayName("has a warning if the data is no object")
    void wrongShape() {
        final DiagnosticContext context = DiagnosticContext.create();

        final JsonElement result = migrate(fixWith(Rules.groupFields(OPS, "position", "x", "y")), "[1,2]", context);

        assertThat(result).isEqualTo(JsonParser.parseString("[1,2]"));
        assertThat(context.getReport().warnings()).containsExactly(
                "groupFields(position): nothing was changed, because the data is a list and not an object");
    }

    @Test
    @DisplayName("has the warnings of rules that a fix without a schema applies")
    void fixWithoutSchema() {
        final DiagnosticContext context = DiagnosticContext.create();
        final DataFix<JsonElement> fix = new DataFix<>() {
            @Override
            public @NotNull String name() {
                return "plain";
            }

            @Override
            public @NotNull DataVersion fromVersion() {
                return V1;
            }

            @Override
            public @NotNull DataVersion toVersion() {
                return V2;
            }

            @Override
            @SuppressWarnings("unchecked")
            public @NotNull Dynamic<JsonElement> apply(@NotNull final TypeReference type,
                                                       @NotNull final Dynamic<JsonElement> input,
                                                       @NotNull final DataFixerContext context) {
                final Typed<?> result = Rules.renameField(OPS, "a", "b").apply(new Typed<>(Type.PASSTHROUGH, input));
                return (Dynamic<JsonElement>) result.value();
            }
        };

        migrate(fix, "{\"a\":1,\"b\":2}", context);

        assertThat(context.getReport().warnings()).hasSize(1);
    }

    @Test
    @DisplayName("receives warnings only while the action runs, also with nested contexts and exceptions")
    void contextIsBoundForTheAction() {
        final DiagnosticContextImpl outer = (DiagnosticContextImpl) DiagnosticContext.create();
        final DiagnosticContextImpl inner = (DiagnosticContextImpl) DiagnosticContext.create();

        RuleWarnings.callWith(outer, () -> {
            assertThatThrownBy(() -> RuleWarnings.callWith(inner, () -> {
                RuleWarnings.warn("inside");
                throw new IllegalStateException("stop");
            })).hasMessage("stop");
            RuleWarnings.warn("outside {}");
            return null;
        });
        RuleWarnings.warn("without a context");

        assertThat(inner.warnLogs()).singleElement().hasToString("[WARN] inside");
        assertThat(outer.warnLogs()).singleElement().hasToString("[WARN] outside {}");
    }
}
