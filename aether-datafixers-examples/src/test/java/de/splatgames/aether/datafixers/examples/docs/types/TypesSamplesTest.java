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

package de.splatgames.aether.datafixers.examples.docs.types;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.Settings;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.testkit.harness.SchemaTester;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TypesSamplesTest {

    @Test
    void decodesTheCurrentVersionAndWritesItAgain() {
        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(new DataVersion(2), new TypedMigrations());

        Settings settings = TypedSettings.load(fixer, json("types/decode-before.json"));

        assertThat(settings.toString()).isEqualTo(text("types/decode-output.txt"));
        assertThat(TypedSettings.save(fixer, settings)).isEqualTo(json("types/encode-after.json"));
    }

    @Test
    void describesAndChecksDeclaredTypes() throws Exception {
        String described = Stream.of(EditorTypes.window(), EditorTypes.settings())
                .map(template -> template.apply(TypeFamily.empty()).describe())
                .collect(Collectors.joining("\n"));
        String checked = DocsFiles.output(() -> {
            EditorTypes.check(EditorTypes.window(), data("{\"width\":1280,\"height\":800}"));
            EditorTypes.check(EditorTypes.window(), data("{\"width\":1280}"));
            EditorTypes.check(EditorTypes.window(),
                    data("{\"width\":\"wide\",\"height\":800}"));
            EditorTypes.check(EditorTypes.panel(), data("{\"kind\":\"outline\"}"));
        });
        assertThat(checked.strip()).isEqualTo(text("types/dsl-check-output.txt"));
        assertThat(described).isEqualTo(text("types/dsl-describe.txt"));
    }

    @Test
    void readsTheDeclaredSettings() {
        Dynamic<?> settings = data(
                "{\"theme\":\"dark\",\"window\":{\"width\":1,\"height\":2},"
                        + "\"recent\":[\"a.md\"]}");
        Type<?> type = EditorTypes.settings().apply(TypeFamily.empty());

        assertThat(type.read(settings).isSuccess()).isTrue();
    }

    @Test
    void aSchemaKeepsTheTypesOfThePreviousVersion() {
        SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        EditorSchemas.register(schemas);

        SchemaTester.forSchema(schemas.require(new DataVersion(2)))
                .containsType("settings").containsType("keymap").containsType("session").verify();
        SchemaTester.forSchema(schemas.require(new DataVersion(1)))
                .containsType("keymap").doesNotContainType("session").verify();
    }

    @Test
    void codecs() throws Exception {
        String output = DocsFiles.output(() -> CodecBasics.main(new String[0]));
        String range = EditorCodecs.FONT_SIZE.parse(data("400")).error().orElseThrow();

        assertThat(EditorCodecs.SAVE_INTERVAL.parse(data("90")).result())
                .contains(Duration.ofSeconds(90));
        assertThat(EditorCodecs.SAVE_INTERVAL.encodeStart(GsonOps.INSTANCE, Duration.ofMinutes(2))
                .result()).contains(new JsonPrimitive(120L));
        assertThat(EditorCodecs.FONT_SIZE.parse(data("14")).result()).contains(14);
        assertThat(EditorCodecs.FONTS.parse(data("\"Fira Code\"")).result())
                .contains(List.of("Fira Code"));
        assertThat(EditorCodecs.FONTS.parse(data("[\"Fira Code\",\"mono\"]")).result())
                .contains(List.of("Fira Code", "mono"));
        assertThat(EditorCodecs.FONTS.encodeStart(GsonOps.INSTANCE, List.of("Fira Code")).result())
                .contains(JsonParser.parseString("[\"Fira Code\"]"));
        assertThat(output.strip()).isEqualTo(text("types/codec-basics-output.txt"));
        assertThat(range).isEqualTo(text("types/codec-range-error.txt"));
    }

    @Test
    void resultsAreChained() throws Exception {
        assertThat(ReadFontSize.fontSizeOrDefault(data("{\"fontSize\":14}"))).isEqualTo(14);
        assertThat(DocsFiles.output(() -> {
            assertThat(ReadFontSize.fontSizeOrDefault(data("{}"))).isEqualTo(12);
            assertThat(ReadFontSize.fontSizeOrDefault(data("{\"fontSize\":400}"))).isEqualTo(12);
        }).strip()).isEqualTo(text("types/result-chain-output.txt"));
    }

    @Test
    void findersReachIntoLists() throws Exception {
        assertThat(DocsFiles.output(() -> FinderBasics.print(
                data(text("types/finder-basics-before.json")))).strip())
                .isEqualTo(text("types/finder-basics-output.txt"));
    }

    private static Dynamic<JsonElement> data(String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static JsonElement json(String file) {
        return JsonParser.parseString(DocsFiles.text(file));
    }

    private static String text(String file) {
        return DocsFiles.text(file).strip();
    }

    private static final class TypedMigrations implements DataFixerBootstrap {

        @Override
        public void registerSchemas(SchemaRegistry schemas) {
            schemas.register(new SettingsSchemaV2());
        }

        @Override
        public void registerFixes(FixRegistrar fixes) {
            fixes.register(new TypeReference("settings"), new RenameTheme<JsonElement>());
        }
    }
}
