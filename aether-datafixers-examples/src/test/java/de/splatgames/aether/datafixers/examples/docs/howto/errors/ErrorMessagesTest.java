/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.howto.errors;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.DecodeException;
import de.splatgames.aether.datafixers.api.exception.EncodeException;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.SimpleType;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.diagnostic.DiagnosticContextImpl;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Every message quoted on the pages "Exceptions and messages" and "Migration problems and fixes". */
class ErrorMessagesTest {

    private static final GsonOps OPS = GsonOps.INSTANCE;
    private static final TypeReference SETTINGS = new TypeReference("settings");
    private static final TypeRewriteRule RENAME = Rules.renameField(OPS, "colorScheme", "theme");

    @Test
    void aFailingFixNamesItselfAndTheCause() {
        Throwable failure = catchThrowable(() -> run(plain("font-size", data ->
                data.set("fontSize", data.createInt(data.get("fontSize").asInt()
                        .getOrThrow(IllegalArgumentException::new)))), "{\"fontSize\":\"14px\"}"));
        assertThat(failure).isInstanceOf(FixException.class).hasToString(
                "FixException: Fix 'font-size' failed: Not a number: string "
                        + "[context: fix=font-size, version=1->2, type=settings]");
        assertThat(failure.getCause()).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Not a number: string");
    }

    @Test
    void aMissingFieldReadWithGet() {
        assertThatThrownBy(() -> run(plain("lower-case", data ->
                data.set("theme", data.createString(data.get("theme").asString().orElse("light")))), "{}"))
                .isInstanceOf(FixException.class)
                .hasCauseInstanceOf(NullPointerException.class)
                .hasMessage("Fix 'lower-case' failed: Cannot invoke "
                        + "\"de.splatgames.aether.datafixers.api.dynamic.Dynamic.asString()\" because the return value"
                        + " of \"de.splatgames.aether.datafixers.api.dynamic.Dynamic.get(String)\" is null");
    }

    @Test
    void otherReasonsInsideAFix() {
        assertThatThrownBy(() -> run(plain("empty", data -> null), "{}"))
                .hasMessage("Fix 'empty' failed: Fix 'empty' returned null");
        assertThatThrownBy(() -> run(plain("mixed", data -> data.set("a", jackson("1"))), "{}"))
                .hasMessage("Fix 'mixed' failed: DynamicOps mismatch");
        assertThatThrownBy(() -> run(ruled(schema(1, false), schema(2, false)), "{}"))
                .hasMessage("Fix 'ruled' failed: Missing type for reference: TypeReference{id='settings'}")
                .hasCauseInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> run(ruled(schema(2, true)), "{}"))
                .hasMessage("Fix 'ruled' failed: No schema found for version: DataVersion{version=1}")
                .hasCauseInstanceOf(IllegalStateException.class);
        assertThat(run(ruled(schema(1, true)), "{\"colorScheme\":\"dark\"}")).hasToString("{\"theme\":\"dark\"}");
        assertThatThrownBy(() -> run(ruled(new Schema(1, null) { }), "{}"))
                .hasMessage("Fix 'ruled' failed: Subclasses must override createTypeRegistry() "
                        + "to provide a TypeRegistry implementation")
                .hasCauseInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aFunctionThatReturnsNull() {
        String noTheme = "{\"fontSize\":14}";
        assertThatThrownBy(() -> run(plain("copy", data -> data.set("theme", data.get("colorScheme"))), noTheme))
                .hasMessage("Fix 'copy' failed: newValue must not be null");
        for (TypeRewriteRule rule : List.of(
                Rules.transformField(OPS, "fontSize", value -> null),
                Rules.transformFieldAt(OPS, "fontSize", value -> null),
                Rules.batch(OPS, batch -> batch.set("theme", data -> data.get("colorScheme"))),
                Rules.batch(OPS, batch -> batch.addIfMissing("theme", data -> data.get("colorScheme"))),
                Rules.batch(OPS, batch -> batch.transform("fontSize", value -> null)))) {
            assertThatThrownBy(() -> run(ruled(rule, schema(1, true), schema(2, true)), noTheme))
                    .isInstanceOf(FixException.class).hasMessage("Fix 'ruled' failed: newValue must not be null");
        }
        assertThatThrownBy(() -> run(ruled(Rules.dynamicTransform("all", OPS, data -> null),
                schema(1, true), schema(2, true)), noTheme))
                .isInstanceOf(FixException.class).hasMessage("Fix 'ruled' failed: dynamic must not be null");
    }

    @Test
    void aFixWithRulesNeedsTheRegistry() {
        assertThatThrownBy(() -> fixer(schemas -> { }, fixes -> fixes.register(SETTINGS,
                new SchemaDataFix("ruled", new DataVersion(1), new DataVersion(2), null) {
                    @Override
                    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
                        return RENAME;
                    }
                }))).isInstanceOf(NullPointerException.class).hasMessage("schemas must not be null");
    }

    @Test
    void aFixBeyondTheCurrentVersionDoesNotRun() {
        AetherDataFixer fixer = fixer(schemas -> { }, fixes -> fixes.register(SETTINGS,
                fix("new", 2, 3, data -> data.set("language", data.createString("en")))));
        assertThat(fixer.currentVersion()).isEqualTo(new DataVersion(2));
        assertThat(fixer.update(settings("{}"), new DataVersion(1), fixer.currentVersion()).value().value())
                .hasToString("{}");
    }

    @Test
    void anErrorIsNotWrapped() {
        assertThatThrownBy(() -> run(plain("deep", data -> {
            throw new StackOverflowError();
        }), "{}")).isInstanceOf(StackOverflowError.class);
    }

    @Test
    void versionsAreCheckedBeforeAnyFixRuns() {
        AetherDataFixer fixer = plain("same", data -> data);
        TaggedDynamic data = settings("{}");
        assertThatThrownBy(() -> fixer.update(data, new DataVersion(2), new DataVersion(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("fromVersion (DataVersion{version=2}) must be <= toVersion (DataVersion{version=1})");
        assertThatThrownBy(() -> fixer.update(data, new DataVersion(1), new DataVersion(3)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("toVersion must be <= currentVersion");
        assertThatThrownBy(() -> new DataVersion(-1))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Version must be non-negative");
        assertThatThrownBy(() -> new TypeReference(""))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("TypeReference id cannot be empty");
    }

    @Test
    void registrationMistakes() {
        assertThatThrownBy(() -> fixer(schemas -> { }, fixes -> fixes.register(SETTINGS, fix("back", 2, 1, d -> d))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("fix.fromVersion must be <= fix.toVersion for fix 'back'");
        assertThatThrownBy(() -> new Schema(1, null) {
            {
                registerType(SETTINGS, DSL.remainder());
            }
        }).isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot register types outside of registerTypes()");
        SchemaRegistry[] kept = new SchemaRegistry[1];
        fixer(schemas -> kept[0] = schemas, fixes -> { });
        assertThatThrownBy(() -> kept[0].register(schema(1, true)))
                .isInstanceOf(IllegalStateException.class).hasMessage("Registry is frozen and cannot be modified");
    }

    @Test
    void gsonRulesOnJacksonDataReturnGsonData() {
        TaggedDynamic data = new TaggedDynamic(SETTINGS, jackson("{\"colorScheme\":\"dark\"}"));
        TaggedDynamic result = ruled(schema(1, true), schema(2, true))
                .update(data, new DataVersion(1), new DataVersion(2));
        assertThatThrownBy(() -> {
            JsonNode node = (JsonNode) result.value().value();
        }).isInstanceOf(ClassCastException.class).hasMessageStartingWith(
                "class com.google.gson.JsonObject cannot be cast to class com.fasterxml.jackson.databind.JsonNode");
    }

    @Test
    void readingIntoAnObject() {
        AetherDataFixer fixer = fixer(schemas -> schemas.register(recordSchema()), fixes -> { });
        DataVersion version = new DataVersion(2);
        assertThatThrownBy(() -> fixer.decode(version, settings("{}")))
                .isInstanceOf(DecodeException.class)
                .hasToString("DecodeException: Failed to decode: Missing field: fontSize [context: settings]");
        assertThatThrownBy(() -> fixer.decode(version, settings("{\"fontSize\":\"big\"}")))
                .isInstanceOf(DecodeException.class).hasMessage("Failed to decode: Not a number: string");
        assertThatThrownBy(() -> fixer.decode(new DataVersion(1), settings("{}")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No schema found for version: DataVersion{version=1}");
        assertThatThrownBy(() -> fixer.decode(version,
                new TaggedDynamic(new TypeReference("profile"), settings("{}").value())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Missing type for reference: TypeReference{id='profile'}");
        assertThatThrownBy(() -> fixer.encode(version, SETTINGS, 100, OPS))
                .isInstanceOf(EncodeException.class)
                .hasToString("EncodeException: Failed to encode: Value 100 outside of range [6, 72] "
                        + "[context: settings]");
    }

    @Test
    void valuesOfAnotherType() {
        Dynamic<JsonElement> object = new Dynamic<>(OPS, JsonParser.parseString("{\"a\":1}"));
        Dynamic<JsonElement> number = object.get("a");
        assertThat(number.asString().error()).contains("Not a string: number");
        assertThat(number.asBoolean().error()).contains("Not a boolean: number");
        assertThat(number.asListStream().error()).contains("Not an array: number");
        assertThat(number.asMapStream().error()).contains("Not an object: number");
        assertThat(object.asInt().error()).contains("Not a primitive: object");
        assertThat(object.asString().error()).contains("Not a primitive: object");
        assertThat(object.asListStream().error()).contains("Not an array: object");
        assertThat(Codecs.intRange(6, 72).parse(OPS, OPS.createInt(100)).error())
                .contains("Value 100 outside of range [6, 72]");
        assertThat(Codecs.either(Codecs.INT, Codecs.BOOL).parse(OPS, OPS.createString("x")).error())
                .contains("Neither left nor right codec matched: Not a number: string / Not a boolean: string");
        assertThat(Codecs.nonEmptyString().parse(OPS, OPS.createString("")).error())
                .contains("String cannot be empty");
    }

    @Test
    void oneReportPerContext() {
        DiagnosticContext context = DiagnosticContext.create();
        assertThatThrownBy(context::getReport).isInstanceOf(IllegalStateException.class)
                .hasMessage("Migration was not started. Call startMigration() first.");
        AetherDataFixer fixer = plain("same", data -> data);
        fixer.update(settings("{}"), new DataVersion(1), new DataVersion(2), context);
        assertThatThrownBy(() -> fixer.update(settings("{}"), new DataVersion(1), new DataVersion(2), context))
                .isInstanceOf(IllegalStateException.class).hasMessage("Migration already started");
        context.getReport();
        assertThatThrownBy(() -> fixer.update(settings("{}"), new DataVersion(1), new DataVersion(2), context))
                .isInstanceOf(IllegalStateException.class).hasMessage("Report already built");
        DiagnosticContextImpl reused = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        fixer.update(settings("{}"), new DataVersion(1), new DataVersion(2), reused);
        reused.clear();
        fixer.update(settings("{}"), new DataVersion(1), new DataVersion(2), reused);
        assertThat(reused.getReport().fixCount()).isEqualTo(1);
    }

    private static Object run(AetherDataFixer fixer, String json) {
        return fixer.update(settings(json), new DataVersion(1), new DataVersion(2)).value().value();
    }

    private static TaggedDynamic settings(String json) {
        return new TaggedDynamic(SETTINGS, new Dynamic<>(OPS, JsonParser.parseString(json)));
    }

    /** Data of another format, typed the way it reaches a fix after an unchecked cast. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Dynamic<JsonElement> jackson(String json) {
        try {
            JsonNode node = JacksonJsonOps.INSTANCE.mapper().readTree(json);
            return (Dynamic) new Dynamic<>(JacksonJsonOps.INSTANCE, node);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static AetherDataFixer plain(String name, UnaryOperator<Dynamic<JsonElement>> change) {
        return fixer(schemas -> { }, fixes -> fixes.register(SETTINGS, fix(name, 1, 2, change)));
    }

    private static AetherDataFixer ruled(Schema... versions) {
        return ruled(RENAME, versions);
    }

    private static AetherDataFixer ruled(TypeRewriteRule rule, Schema... versions) {
        SchemaRegistry[] kept = new SchemaRegistry[1];
        return fixer(schemas -> {
            kept[0] = schemas;
            for (Schema version : versions) {
                schemas.register(version);
            }
        }, fixes -> fixes.register(SETTINGS,
                new SchemaDataFix("ruled", new DataVersion(1), new DataVersion(2), kept[0]) {
                    @Override
                    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
                        return rule;
                    }
                }));
    }

    private static AetherDataFixer fixer(Consumer<SchemaRegistry> schemas, Consumer<FixRegistrar> fixes) {
        return new DataFixerRuntimeFactory().create(new DataVersion(2), new DataFixerBootstrap() {
            @Override
            public void registerSchemas(SchemaRegistry registry) {
                schemas.accept(registry);
            }

            @Override
            public void registerFixes(FixRegistrar registrar) {
                fixes.accept(registrar);
            }
        });
    }

    private static Schema schema(int version, boolean withSettings) {
        return new Schema(version, null) {
            @Override
            protected TypeRegistry createTypeRegistry() {
                return new SimpleTypeRegistry();
            }

            @Override
            protected void registerTypes() {
                if (withSettings) {
                    registerType(SETTINGS, DSL.remainder());
                }
            }
        };
    }

    private static Schema recordSchema() {
        Codec<Integer> fontSize = Codecs.intRange(6, 72).fieldOf("fontSize").codec();
        return new Schema(2, null) {
            @Override
            protected TypeRegistry createTypeRegistry() {
                return new SimpleTypeRegistry();
            }

            @Override
            protected void registerTypes() {
                registerType(new SimpleType<>(SETTINGS, fontSize));
            }
        };
    }

    private static DataFix<JsonElement> fix(String name, int from, int to,
                                            UnaryOperator<Dynamic<JsonElement>> change) {
        return new DataFix<>() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public DataVersion fromVersion() {
                return new DataVersion(from);
            }

            @Override
            public DataVersion toVersion() {
                return new DataVersion(to);
            }

            @Override
            public Dynamic<JsonElement> apply(TypeReference type, Dynamic<JsonElement> input,
                                              DataFixerContext context) {
                return change.apply(input);
            }
        };
    }
}
