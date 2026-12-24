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

package de.splatgames.aether.datafixers.examples.docs.howto.concepts;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import de.splatgames.aether.datafixers.examples.docs.howto.NormalizeTheme;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part3.SettingsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Proves the statements of the concept pages in the group "How migrations work". */
class ConceptSamplesTest {

    private static final TypeReference SETTINGS = SettingsMigrations.SETTINGS;
    private static final TypeReference KEYMAP = new TypeReference("keymap");

    // How a migration runs

    @Test
    void showsTheDataAfterEachFix() {
        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(SettingsMigrations.CURRENT, new SettingsMigrations());
        JsonElement old = file("steps-before.json");

        TaggedDynamic middle = fixer.update(tagged(SETTINGS, old), new DataVersion(1), new DataVersion(2));
        assertThat(pretty(middle.value().value())).isEqualTo(text("steps-middle.json"));

        JsonElement current = MigrateSettings.migrate(fixer, old, 1);
        assertThat(pretty(current)).isEqualTo(text("steps-after.json"));
        assertThat(old).isEqualTo(file("steps-before.json"));
    }

    // Data, type names, and versions

    @Test
    void aFixDoesNotReachDataOfAnotherTypeInside() {
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(KEYMAP,
                fix("rename-save", 1, 2, data -> rename(data, "savefile", "save"))));

        assertThat(pretty(update(fixer, KEYMAP, file("keymap-before.json"), 1, 2)))
                .isEqualTo(text("keymap-after.json"));
        assertThat(update(fixer, SETTINGS, file("nested-before.json"), 1, 2))
                .isEqualTo(file("nested-before.json"));
    }

    @Test
    void aTypeWithoutFixesPassesThrough() {
        AetherDataFixer fixer = fixer(4, fixes -> fixes.register(SETTINGS,
                fix("any", 3, 4, data -> data.set("changed", data.createBoolean(true)))));
        assertThat(update(fixer, KEYMAP, json("{\"save\":\"ctrl+s\"}"), 3, 4))
                .isEqualTo(json("{\"save\":\"ctrl+s\"}"));
    }

    // Missing, unknown, and unexpected values

    @Test
    void aFallbackDeletesWhatTheCarefulFixKeeps() {
        assertAutoSave("\"on\"", "true", "true");
        assertAutoSave("\"off\"", "false", "false");
        assertAutoSave("true", "false", "true");
        assertAutoSave("\"sometimes\"", "false", "\"sometimes\"");
        assertAutoSave("null", "false", "null");
        AetherDataFixer fixer = autoSaveFixer(ConceptSamplesTest::careless);
        assertThat(update(fixer, SETTINGS, json("{\"theme\":\"dark\"}"), 1, 2))
                .isEqualTo(json("{\"theme\":\"dark\"}"));
    }

    @Test
    void missingNullAndNestedValues() {
        Dynamic<JsonElement> missing = dynamic("{}");
        assertThat(missing.get("theme")).isNull();
        assertThat(missing.has("theme")).isFalse();
        assertThat(missing.getOptional("theme")).isEmpty();

        Dynamic<JsonElement> none = dynamic("{\"theme\":null}");
        assertThat(none.get("theme")).isNotNull();
        assertThat(none.has("theme")).isTrue();
        assertThat(none.getOptional("theme")).isPresent();
        assertThat(none.get("theme").asString().result()).isEmpty();
        assertThat(none.update("theme", value -> value)).isEqualTo(none);

        Dynamic<JsonElement> list = dynamic("[\"theme\"]");
        assertThat(list.get("theme")).isNull();
        assertThat(list.has("theme")).isFalse();

        Dynamic<JsonElement> number = dynamic("{\"theme\":7}");
        assertThat(number.get("theme").asString().result()).isEmpty();
    }

    @Test
    void addFieldKeepsNull() {
        AetherDataFixer fixer = ruleFixer(Rules.addField(GsonOps.INSTANCE, "theme", dynamic("\"light\"")));
        assertThat(update(fixer, SETTINGS, json("{}"), 1, 2)).isEqualTo(json("{\"theme\":\"light\"}"));
        assertThat(update(fixer, SETTINGS, json("{\"theme\":null}"), 1, 2)).isEqualTo(json("{\"theme\":null}"));
        assertThat(update(fixer, SETTINGS, json("{\"theme\":7}"), 1, 2)).isEqualTo(json("{\"theme\":7}"));
    }

    @Test
    void readingANumberAsIntCutsIt() {
        assertThat(dynamic("14.7").asInt().result()).contains(14);
        assertThat(dynamic("5000000000").asInt().result()).contains(705032704);
        assertThat(dynamic("5000000000").asLong().result()).contains(5000000000L);
        assertThat(dynamic("14.7").asDouble().result()).contains(14.7);
        assertThat(dynamic("\"14\"").asInt().result()).isEmpty();
    }

    @Test
    void anEmptyFallbackDeletesAListOfAnotherShape() {
        Dynamic<JsonElement> recent = dynamic("{\"0\":\"notes.md\"}");
        Dynamic<JsonElement> careless =
                recent.createList(recent.asListStream().result().orElse(Stream.empty()));
        assertThat(careless.value()).isEqualTo(json("[]"));
    }

    @Test
    void setReplacesAnExistingValue() {
        assertThat(dynamic("{\"theme\":\"dark\"}").set("theme", dynamic("\"light\"")).value())
                .isEqualTo(json("{\"theme\":\"light\"}"));
    }

    @Test
    void someRulesReplaceAnExistingTargetAndOneKeepsIt() {
        GsonOps ops = GsonOps.INSTANCE;
        assertRule(Rules.setField(ops, "a", dynamic("3")), "{\"a\":1}", "{\"a\":3}");
        assertRule(Rules.moveField(ops, "a", "b"), "{\"a\":1,\"b\":2}", "{\"b\":1}");
        assertRule(Rules.copyField(ops, "a", "b"), "{\"a\":1,\"b\":2}", "{\"a\":1,\"b\":1}");
        assertRule(Rules.flattenField(ops, "window"), "{\"width\":5,\"window\":{\"width\":1}}", "{\"width\":1}");
        assertRule(Rules.addField(ops, "a", dynamic("3")), "{\"a\":1}", "{\"a\":1}");
    }

    @Test
    void theCheckForAnObjectKeepsAValueOfAnotherShape() {
        UnaryOperator<Dynamic<JsonElement>> change = window -> window.isMap()
                ? window.set("maximized", window.createBoolean(false))
                : window;
        for (String other : new String[]{"\"1280x800\"", "7", "null", "[1]"}) {
            JsonElement old = json("{\"window\":" + other + "}");
            assertThat(dynamic(old.toString()).update("window", change::apply).value()).isEqualTo(old);
        }
        assertThat(dynamic("{\"window\":{}}").update("window", change::apply).value())
                .isEqualTo(json("{\"window\":{\"maximized\":false}}"));
    }

    @Test
    void theStrictFixStopsForNullAndPassesAMissingTheme() {
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(SETTINGS, new NormalizeTheme()));
        for (String theme : new String[]{"7", "null"}) {
            assertThatThrownBy(() -> update(fixer, SETTINGS, json("{\"theme\":" + theme + "}"), 1, 2))
                    .isInstanceOf(FixException.class);
        }
        assertThat(update(fixer, SETTINGS, json("{\"fontSize\":14}"), 1, 2)).isEqualTo(json("{\"fontSize\":14}"));
    }

    // What happens when a fix fails

    @Test
    void loadsAFileWithoutAVersionAsVersion1(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("settings.json"), "{\"theme\":\"Dark\"}");
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(SETTINGS, new NormalizeTheme()));
        assertThat(LoadOrFail.load(fixer, file)).isEqualTo(json("{\"theme\":\"dark\",\"version\":2}"));
    }

    @Test
    void refusesAFileFromANewerRelease(@TempDir Path directory) throws IOException {
        String text = "{\"version\":3,\"theme\":\"dark\"}";
        Path file = Files.writeString(directory.resolve("settings.json"), text);
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(SETTINGS, new NormalizeTheme()));
        assertThatThrownBy(() -> LoadOrFail.load(fixer, file))
                .isInstanceOf(IOException.class)
                .hasMessage("settings.json was saved by a newer version.");
        assertThat(file).hasContent(text);
    }

    @Test
    void refusesUnreadableText(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("settings.json");
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(SETTINGS, new NormalizeTheme()));
        for (String text : new String[]{"", "{\"theme\":", "[1]", "{\"version\":\"new\"}", "{\"version\":null}"}) {
            Files.writeString(file, text);
            assertThatThrownBy(() -> LoadOrFail.load(fixer, file)).as(text)
                    .isInstanceOf(IOException.class)
                    .hasMessage("Cannot read settings.json.")
                    .hasCauseInstanceOf(RuntimeException.class);
            assertThat(file).hasContent(text);
        }
    }

    @Test
    void aFixThatEditsTheParsedObjectChangesTheInput() {
        JsonElement old = json("{\"colorScheme\":\"dark\"}");
        AetherDataFixer fixer = fixer(3, fixes -> {
            fixes.register(SETTINGS, fix("edit", 1, 2, data -> {
                data.value().getAsJsonObject().remove("colorScheme");
                return data;
            }));
            fixes.register(SETTINGS, fix("fail", 2, 3, data -> {
                throw new IllegalArgumentException("Unknown theme");
            }));
        });
        assertThatThrownBy(() -> update(fixer, SETTINGS, old, 1, 3)).isInstanceOf(FixException.class);
        assertThat(old).isEqualTo(json("{}"));
    }

    @Test
    void aFixExceptionOfYourOwnGetsNoDetails() {
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(SETTINGS, fix("own", 1, 2, data -> {
            throw new FixException("Unknown theme");
        })));
        assertThatThrownBy(() -> update(fixer, SETTINGS, json("{}"), 1, 2))
                .isInstanceOfSatisfying(FixException.class, e -> assertThat(e.getFixName()).isNull());
    }

    @Test
    void aFailureKeepsTheFile(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("settings.json"), "{\"version\":1,\"theme\":7}");
        AetherDataFixer fixer = fixer(2, fixes -> fixes.register(SETTINGS, new NormalizeTheme()));

        assertThatThrownBy(() -> LoadOrFail.load(fixer, file))
                .isInstanceOf(IOException.class)
                .hasMessage("Cannot update settings.json. The file was not changed.")
                .cause().isInstanceOf(FixException.class)
                .satisfies(e -> assertThat(e + "\n").isEqualTo(text("failure-message.txt")))
                .satisfies(e -> assertThat(e.getMessage()).isEqualTo("Fix 'normalize-theme' failed: Not a string: 7"))
                .hasCauseInstanceOf(IllegalArgumentException.class);
        assertThat(file).hasContent("{\"version\":1,\"theme\":7}");

        Files.writeString(file, "{\"version\":1,\"theme\":\"Dark\"}");
        assertThat(LoadOrFail.load(fixer, file)).isEqualTo(json("{\"version\":2,\"theme\":\"dark\"}"));
    }

    @Test
    void aLaterFailureLosesTheWorkOfTheEarlierFixesAndKeepsTheInput() {
        JsonElement old = json("{\"colorScheme\":7}");
        AetherDataFixer fixer = fixer(3, fixes -> {
            fixes.register(SETTINGS, fix("rename", 1, 2, data -> rename(data, "colorScheme", "theme")));
            fixes.register(SETTINGS, fix("fail", 2, 3, data -> {
                throw new IllegalArgumentException("Unknown theme");
            }));
        });
        assertThatThrownBy(() -> update(fixer, SETTINGS, old, 1, 3))
                .isInstanceOfSatisfying(FixException.class, e -> {
                    assertThat(e.getFixName()).isEqualTo("fail");
                    assertThat(e.getFromVersion()).isEqualTo(new DataVersion(2));
                    assertThat(e.getToVersion()).isEqualTo(new DataVersion(3));
                    assertThat(e.getTypeReference()).isEqualTo(SETTINGS);
                });
        assertThat(old).isEqualTo(json("{\"colorScheme\":7}"));
    }

    @Test
    void whatIsWrappedAndWhatIsNot() {
        AetherDataFixer nothing = fixer(2, fixes -> fixes.register(SETTINGS, fix("null", 1, 2, data -> null)));
        assertThatThrownBy(() -> update(nothing, SETTINGS, json("{}"), 1, 2)).isInstanceOf(FixException.class);

        AetherDataFixer error = fixer(2, fixes -> fixes.register(SETTINGS, fix("error", 1, 2, data -> {
            throw new StackOverflowError();
        })));
        assertThatThrownBy(() -> update(error, SETTINGS, json("{}"), 1, 2)).isInstanceOf(StackOverflowError.class);

        assertThatIllegalArgumentException().isThrownBy(() -> update(nothing, SETTINGS, json("{}"), 1, 3));
        assertThatIllegalArgumentException().isThrownBy(() -> update(nothing, SETTINGS, json("{}"), 2, 1));
    }

    // When you need a schema

    @Test
    void aRuleBasedFixNeedsASchemaWithTheType() {
        AetherDataFixer noSchema = rule(1, 2, new int[0], SETTINGS);
        assertThatThrownBy(() -> update(noSchema, SETTINGS, json("{\"a\":1}"), 1, 2))
                .isInstanceOf(FixException.class).hasCauseInstanceOf(IllegalStateException.class);

        AetherDataFixer otherType = rule(1, 2, new int[]{1, 2}, KEYMAP);
        assertThatThrownBy(() -> update(otherType, SETTINGS, json("{\"a\":1}"), 1, 2))
                .isInstanceOf(FixException.class).hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void aSchemaDoesNotCheckTheData() {
        AetherDataFixer fixer = rule(1, 2, new int[]{1, 2}, SETTINGS);
        assertThat(update(fixer, SETTINGS, json("{\"fontSize\":{\"x\":null}}"), 1, 2))
                .isEqualTo(json("{\"fontSize\":{\"x\":null}}"));
        assertThat(update(fixer, SETTINGS, json("[1,2]"), 1, 2)).isEqualTo(json("[1,2]"));
    }

    // Register schemas and fixes

    @Test
    void checksTheRegistration() throws Exception {
        assertThat(DocsFiles.output(() -> CheckRegistration.check(DocsFiles.path("howto/concepts/check-before.json"))))
                .isEqualTo(text("check-output.txt"));
    }

    @Test
    void mistakesInTheBootstrap() {
        DataFix<JsonElement> rename = fix("rename", 1, 2, data -> rename(data, "a", "b"));

        AetherDataFixer notRaised = fixer(1, fixes -> fixes.register(SETTINGS, rename));
        assertThat(update(notRaised, SETTINGS, json("{\"a\":1}"), 1, 1)).isEqualTo(json("{\"a\":1}"));

        assertThatNullPointerException().isThrownBy(() -> new RenameRule(1, 2, null))
                .withMessage("schemas must not be null");
        assertThatIllegalArgumentException().isThrownBy(() -> fixer(2,
                fixes -> fixes.register(SETTINGS, fix("back", 2, 1, data -> data))));

        FixRegistrar[] kept = new FixRegistrar[1];
        fixer(2, fixes -> kept[0] = fixes);
        assertThatIllegalStateException().isThrownBy(() -> kept[0].register(SETTINGS, rename));
    }

    private static void assertAutoSave(String old, String careless, String careful) {
        JsonElement input = json("{\"autoSave\":" + old + "}");
        assertThat(update(autoSaveFixer(ConceptSamplesTest::careless), SETTINGS, input, 1, 2))
                .isEqualTo(json("{\"autoSave\":" + careless + "}"));
        AetherDataFixer keeping =
                ruleFixer(Rules.transformField(GsonOps.INSTANCE, "autoSave", AutoSaveValues::toBoolean));
        assertThat(update(keeping, SETTINGS, input, 1, 2))
                .isEqualTo(json("{\"autoSave\":" + careful + "}"));
    }

    private static void assertRule(TypeRewriteRule rule, String before, String after) {
        assertThat(update(ruleFixer(rule), SETTINGS, json(before), 1, 2)).isEqualTo(json(after));
    }

    private static Dynamic<?> careless(Dynamic<?> autoSave) {
        return autoSave.createBoolean(autoSave.asString().result().orElse("").equals("on"));
    }

    private static AetherDataFixer autoSaveFixer(Function<Dynamic<?>, Dynamic<?>> change) {
        return ruleFixer(Rules.transformField(GsonOps.INSTANCE, "autoSave", change::apply));
    }

    private static AetherDataFixer ruleFixer(TypeRewriteRule rule) {
        SchemaRegistry[] schemas = new SchemaRegistry[1];
        return create(2, new int[]{1, 2}, SETTINGS, schemas, fixes -> fixes.register(SETTINGS,
                new SchemaDataFix("rule", new DataVersion(1), new DataVersion(2), schemas[0]) {
                    @Override
                    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
                        return rule;
                    }
                }));
    }

    private static AetherDataFixer rule(int from, int to, int[] versions, TypeReference type) {
        SchemaRegistry[] schemas = new SchemaRegistry[1];
        return create(to, versions, type, schemas,
                fixes -> fixes.register(SETTINGS, new RenameRule(from, to, schemas[0])));
    }

    private static AetherDataFixer fixer(int current, Consumer<FixRegistrar> fixes) {
        return create(current, new int[0], SETTINGS, new SchemaRegistry[1], fixes);
    }

    private static AetherDataFixer create(int current, int[] versions, TypeReference type, SchemaRegistry[] kept,
                                          Consumer<FixRegistrar> register) {
        return new DataFixerRuntimeFactory().create(new DataVersion(current), new DataFixerBootstrap() {
            @Override
            public void registerSchemas(SchemaRegistry schemas) {
                kept[0] = schemas;
                for (int version : versions) {
                    schemas.register(new OneType(version, type));
                }
            }

            @Override
            public void registerFixes(FixRegistrar fixes) {
                register.accept(fixes);
            }
        });
    }

    private static JsonElement update(AetherDataFixer fixer, TypeReference type, JsonElement data, int from, int to) {
        return (JsonElement) fixer.update(tagged(type, data), new DataVersion(from), new DataVersion(to))
                .value().value();
    }

    private static Dynamic<JsonElement> rename(Dynamic<JsonElement> data, String from, String to) {
        Dynamic<JsonElement> value = data.get(from);
        return value == null ? data : data.remove(from).set(to, value);
    }

    private static TaggedDynamic tagged(TypeReference type, JsonElement data) {
        return new TaggedDynamic(type, new Dynamic<>(GsonOps.INSTANCE, data));
    }

    private static Dynamic<JsonElement> dynamic(String json) {
        return new Dynamic<>(GsonOps.INSTANCE, json(json));
    }

    private static JsonElement json(String json) {
        return JsonParser.parseString(json);
    }

    private static JsonElement file(String name) {
        return json(text(name));
    }

    private static String text(String name) {
        return DocsFiles.text("howto/concepts/" + name);
    }

    private static String pretty(Object json) {
        return new GsonBuilder().setPrettyPrinting().create().toJson(json) + "\n";
    }

    private static DataFix<JsonElement> fix(String name, int from, int to, UnaryOperator<Dynamic<JsonElement>> change) {
        return new Step(name, new DataVersion(from), new DataVersion(to), change);
    }

    private record Step(String name, DataVersion fromVersion, DataVersion toVersion,
                        UnaryOperator<Dynamic<JsonElement>> change) implements DataFix<JsonElement> {

        @Override
        public Dynamic<JsonElement> apply(TypeReference type, Dynamic<JsonElement> input, DataFixerContext context) {
            return this.change.apply(input);
        }
    }

    private static final class RenameRule extends SchemaDataFix {

        private RenameRule(int from, int to, SchemaRegistry schemas) {
            super("rename", new DataVersion(from), new DataVersion(to), schemas);
        }

        @Override
        protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
            return Rules.renameField(GsonOps.INSTANCE, "a", "b");
        }
    }

    private static final class OneType extends Schema {

        private final TypeReference type;

        private OneType(int version, TypeReference type) {
            super(version, null);
            this.type = type;
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }

        @Override
        protected void registerTypes() {
            registerType(this.type, DSL.remainder());
        }
    }
}
