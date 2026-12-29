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

package de.splatgames.aether.datafixers.examples.docs.howto.typed;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.DecodeException;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.SimpleType;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import de.splatgames.aether.datafixers.examples.docs.howto.ReadSettings;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameColorScheme;
import de.splatgames.aether.datafixers.examples.docs.howto.Settings;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import de.splatgames.aether.datafixers.examples.docs.types.EditorSchemas;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TypedSamplesTest {

    @Test
    void loadsOldSettingsIntoTheRecord() {
        AetherDataFixer fixer = DocsMigrations.fixer(RenameColorScheme::new);

        Settings settings = LoadSettings.load(fixer, json("howto/typed/old.json"), 1);

        assertThat(settings.toString()).isEqualTo(text("howto/typed/loaded.txt"));
        JsonElement saved = SaveSettings.save(fixer, settings);
        assertThat(saved).isEqualTo(json("howto/typed/saved.json"));
        assertThat(LoadSettings.load(fixer, saved, 2)).isEqualTo(settings);
    }

    @Test
    void namesTheFieldThatStopsReading() {
        AetherDataFixer fixer = DocsMigrations.fixer(RenameColorScheme::new);

        assertThatThrownBy(() -> LoadSettings.load(fixer, json("howto/record-missing.json"), 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(text("howto/typed/missing-output.txt"));
    }

    @Test
    void readsFieldsStrictly() {
        assertThat(error("{\"window\":{\"width\":1,\"height\":2},\"theme\":\"dark\","
                + "\"fontSize\":\"14\"}")).startsWith("Not a number");
        assertThat(error("{\"window\":{\"width\":1,\"height\":2},\"theme\":\"dark\","
                + "\"fontSize\":null}")).isNotEmpty();
        assertThat(error("{\"window\":{\"width\":1,\"height\":2},\"theme\":\"dark\","
                + "\"fontSize\":14,\"language\":null}")).isNotEmpty();
        assertThat(error("{\"window\":{\"width\":1,\"height\":2},\"theme\":\"dark\","
                + "\"fontSize\":14,\"language\":7}")).startsWith("Not a string");
        assertThat(error("{\"theme\":\"dark\",\"fontSize\":14,\"window\":{\"height\":2}}"))
                .isEqualTo("Missing field: width");
        assertThat(error("{}")).isEqualTo(
                "Missing field: theme; Missing field: fontSize; Missing field: window");
        assertThat(error("{\"fontSize\":\"14\"}")).isEqualTo(
                "Missing field: theme; Not a number: string; Missing field: window");
    }

    @Test
    void anOptionalFieldWithTheDefaultIsNotWritten() {
        Settings settings = new Settings("dark", 14, new Settings.Window(1, 2), "en");

        assertThat(ReadSettings.write(settings).getAsJsonObject().has("language")).isFalse();
    }

    @Test
    void keepsAPartThatTheRecordDoesNotDescribe() {
        JsonElement before = json("howto/typed/plugins.json");
        SettingsWithPlugins settings = parse(SettingsWithPlugins.CODEC, before);

        assertThat(SettingsWithPlugins.CODEC.encodeStart(GsonOps.INSTANCE, settings).result())
                .contains(before);
        assertThat(parse(SettingsWithPlugins.CODEC, JsonParser.parseString("{\"theme\":\"a\"}"))
                .pluginData()).isEmpty();
    }

    @Test
    void usesOwnCodecsInARecord() {
        JsonElement before = json("howto/typed/themed.json");
        ThemedSettings settings = parse(ThemedSettings.CODEC, before);

        assertThat(settings.saveInterval()).isEqualTo(Duration.ofSeconds(90));
        assertThat(settings.toString()).isEqualTo(text("howto/typed/themed-output.txt"));
        assertThat(ThemedSettings.CODEC.encodeStart(GsonOps.INSTANCE, settings).result())
                .contains(before);
        assertThat(ThemedSettings.CODEC.parse(data(json("howto/typed/themed-unknown.json"))).error())
                .contains(text("howto/typed/themed-unknown-output.txt"));
    }

    @Test
    void groupsKeepTheJsonFlat() {
        JsonElement before = json("howto/typed/flat.json");
        GroupedSettings settings = parse(GroupedSettings.CODEC, before);

        assertThat(settings.toString()).isEqualTo(text("howto/typed/flat-output.txt"));
        assertThat(GroupedSettings.CODEC.encodeStart(GsonOps.INSTANCE, settings).result())
                .contains(before);
    }

    @Test
    void aListKeepsItsReadableEntries() throws Exception {
        String printed = DocsFiles.output(() -> System.out.println(
                RecentFiles.recentFiles(data(json("howto/typed/recent.json"))).orElse(List.of())));

        assertThat(printed.strip()).isEqualTo(text("howto/typed/recent-output.txt"));
        assertThat(RecentFiles.recentFiles(data(JsonParser.parseString("\"a.md\""))).isError())
                .isTrue();
        assertThat(Codecs.STRING.listOf().parse(data(json("howto/typed/recent.json"))).result())
                .isEmpty();
    }

    @Test
    void aRecordWithABadListEntryHasAPartialResult() {
        DataResult<Files> result = Files.CODEC.parse(data(JsonParser.parseString(
                "{\"theme\":\"dark\",\"recent\":[\"notes.md\",7,\"todo.md\"]}")));

        assertThat(result.result()).isEmpty();
        assertThat(result.promotePartial(message -> { }).result())
                .contains(new Files("dark", List.of("notes.md", "todo.md")));
        DataResult<Files> noTheme = Files.CODEC.parse(data(JsonParser.parseString(
                "{\"recent\":[\"notes.md\",7]}")));
        assertThat(noTheme.promotePartial(message -> { }).isError()).isTrue();
        assertThat(noTheme.error()).hasValueSatisfying(message -> assertThat(message)
                .contains("Missing field: theme", "Not a string: number"));
    }

    @Test
    void aWindowIsReadAndWritten() {
        JsonElement before = JsonParser.parseString("{\"width\":1280,\"height\":800}");
        Window window = parse(Window.CODEC, before);

        assertThat(window).isEqualTo(new Window(1280, 800));
        assertThat(Window.CODEC.encodeStart(GsonOps.INSTANCE, window).result()).contains(before);
    }

    @Test
    void aSchemaHasTheTypesOfTheOneBefore() throws Exception {
        SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        EditorSchemas.register(schemas);

        assertThat(DocsFiles.output(() -> {
            PrintTypes.printTypes(schemas.require(new DataVersion(1)));
            PrintTypes.printTypes(schemas.require(new DataVersion(2)));
        }).strip()).isEqualTo(text("howto/typed/types-output.txt"));
        assertThatThrownBy(() -> new EditorSchemas.Version2(null)
                .require(new TypeReference("settings")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(text("howto/typed/missing-type-output.txt"));
    }

    @Test
    void aVersionReplacesTheDescriptionOfAType() {
        Schema version2 = new EditorSchemas.Version2(new EditorSchemas.Version1());
        Schema version3 = new EditorSchemas.Version3(version2);
        TypeReference settings = new TypeReference("settings");
        Dynamic<JsonElement> empty = data(JsonParser.parseString("{}"));

        assertThat(version2.require(settings).codec().parse(empty).isSuccess()).isTrue();
        assertThat(version3.require(settings).codec().parse(empty).isError()).isTrue();
        assertThat(version3.require(new TypeReference("keymap"))).isNotNull();
    }

    @Test
    void decodeOfAnOpenTypeGivesADynamic() {
        TypeReference reference = new TypeReference("settings");
        SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        schemas.register(new EditorSchemas.Version1());
        AetherDataFixer fixer = new AetherDataFixer(new DataVersion(1), schemas,
                new DataFixerBuilder(new DataVersion(1)).build());
        TaggedDynamic stored = new TaggedDynamic(reference, data(json("howto/record.json")));

        Object decoded = fixer.decode(new DataVersion(1), stored);
        assertThat(decoded).isInstanceOf(Dynamic.class);
        assertThatThrownBy(() -> {
            Settings settings = fixer.decode(new DataVersion(1), stored);
        }).isInstanceOf(ClassCastException.class);
    }

    @Test
    void decodeNamesTheType() {
        TypeReference reference = new TypeReference("settings");
        SimpleTypeRegistry types = new SimpleTypeRegistry();
        types.register(new SimpleType<>(reference, Settings.CODEC));
        SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        schemas.register(new Schema(new DataVersion(2), types));
        AetherDataFixer fixer = new AetherDataFixer(new DataVersion(2), schemas,
                new DataFixerBuilder(new DataVersion(2)).build());

        assertThatThrownBy(() -> fixer.decode(new DataVersion(2),
                new TaggedDynamic(reference, data(json("howto/record-missing.json")))))
                .isInstanceOf(DecodeException.class)
                .hasMessageContaining("Missing field: theme");
    }

    private record Files(String theme, List<String> recent) {

        private static final Codec<Files> CODEC = RecordCodecBuilder.create(files -> files.group(
                Codecs.STRING.fieldOf("theme").forGetter(Files::theme),
                Codecs.STRING.listOf().fieldOf("recent").forGetter(Files::recent)
        ).apply(files, Files::new));
    }

    private static String error(String json) {
        return Settings.CODEC.parse(data(JsonParser.parseString(json))).error().orElseThrow();
    }

    private static <A> A parse(Codec<A> codec, JsonElement json) {
        return codec.parse(data(json)).getOrThrow(IllegalStateException::new);
    }

    private static Dynamic<JsonElement> data(JsonElement json) {
        return new Dynamic<>(GsonOps.INSTANCE, json);
    }

    private static JsonElement json(String file) {
        return JsonParser.parseString(DocsFiles.text(file));
    }

    private static String text(String file) {
        return DocsFiles.text(file).strip();
    }
}
