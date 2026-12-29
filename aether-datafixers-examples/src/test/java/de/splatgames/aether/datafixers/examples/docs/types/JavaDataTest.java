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
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.Settings;
import de.splatgames.aether.datafixers.examples.docs.howto.formats.SettingsMigrations;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JavaDataTest {

    // @start region="howto-ops-use"
    @Test
    void migratesPlainJavaData() {
        Map<String, Object> old = new HashMap<>();
        old.put("colorScheme", "dark");
        old.put("author", null);

        Dynamic<Object> settings =
                new Dynamic<>(JavaOps.INSTANCE, JavaOps.wrap(old));
        Dynamic<Object> current = DataFixTester.forFix(new RenameTheme<>())
                .withInput(settings)
                .forType("settings")
                .apply();

        Map<String, Object> expected = new HashMap<>();
        expected.put("theme", "dark");
        expected.put("author", null);
        assertThat(JavaOps.unwrap(current.value())).isEqualTo(expected);
    }
    // @end

    // @start region="howto-ops-round-trip"
    @Test
    void convertsToJsonAndBackWithoutLoss() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("author", null);
        data.put("fontSize", 14);
        data.put("zoom", 1.25);
        data.put("autoSave", true);
        data.put("window", Map.of("width", 1280));
        data.put("recent", Arrays.asList("notes.md", null, List.of(), Map.of()));

        JsonElement json = GsonOps.INSTANCE.convertTo(
                JavaOps.INSTANCE, JavaOps.wrap(data));
        Object back = JavaOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);

        assertThat(JavaOps.unwrap(back)).isEqualTo(data);
    }
    // @end

    // @start region="howto-ops-existing-fixes"
    static Object migrateWithGsonFixes(
            AetherDataFixer fixer, Object tree, int from, int to) {
        JsonElement json = GsonOps.INSTANCE.convertTo(
                JavaOps.INSTANCE, JavaOps.wrap(tree));
        TaggedDynamic current = fixer.update(
                new TaggedDynamic(new TypeReference("settings"),
                        new Dynamic<>(GsonOps.INSTANCE, json)),
                new DataVersion(from), new DataVersion(to));
        return JavaOps.unwrap(
                current.value().convert(JavaOps.INSTANCE).value());
    }
    // @end

    @Test
    void readsAParsedFileAndWritesItBack() {
        JsonElement json = JsonParser.parseString(
                DocsFiles.text("types/ops-data.json"));

        Object data = JavaOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);

        assertThat(GsonOps.INSTANCE.convertTo(JavaOps.INSTANCE, data))
                .isEqualTo(json);
    }

    @Test
    void wrapReplacesNullAtEveryDepthAndMakesKeysText() {
        Map<Object, Object> raw = new HashMap<>();
        raw.put(1, Arrays.asList("a", null));
        raw.put("author", null);
        Map<String, Object> text = new HashMap<>();
        text.put("1", Arrays.asList("a", null));
        text.put("author", null);

        Dynamic<Object> data = new Dynamic<>(JavaOps.INSTANCE, JavaOps.wrap(raw));

        assertThat(data.get("author")).isEqualTo(data.empty());
        assertThat(data.get("1").asListStream().result().orElseThrow())
                .containsExactly(data.createString("a"), data.empty());
        assertThat(data.asMapStream().result().orElseThrow()).hasSize(2);
        assertThat(JavaOps.unwrap(data.value())).isEqualTo(text);
        assertThat(JavaOps.unwrap(JavaOps.wrap(null))).isNull();
    }

    @Test
    void aRuleNeedsTheOpsOfTheData() {
        Dynamic<?> data = new Dynamic<>(JavaOps.INSTANCE, Map.of("colorScheme", "dark"));

        assertThat(rename(JavaOps.INSTANCE, data)).isEqualTo(Map.of("theme", "dark"));
        assertThat(rename(GsonOps.INSTANCE, data)).isInstanceOf(JsonElement.class);
    }

    private static Object rename(DynamicOps<?> ops, Dynamic<?> data) {
        return ((Dynamic<?>) Rules.renameField(ops, "colorScheme", "theme")
                .applyOrThrow(new Typed<>(Type.PASSTHROUGH, data)).value()).value();
    }

    @Test
    void existingFixesWorkOnConvertedData() {
        AetherDataFixer fixer = new DataFixerRuntimeFactory().create(
                new DataVersion(2), new SettingsMigrations(GsonOps.INSTANCE));
        Map<String, Object> old = new HashMap<>();
        old.put("colorScheme", "dark");
        old.put("author", null);
        Map<String, Object> expected = new HashMap<>();
        expected.put("theme", "dark");
        expected.put("author", null);

        assertThat(migrateWithGsonFixes(fixer, old, 1, 2)).isEqualTo(expected);
    }

    @Test
    void refusesAValueItDoesNotKnow() {
        assertThatThrownBy(() -> JavaOps.INSTANCE.convertTo(
                SnakeYamlOps.INSTANCE, Map.of("day", LocalDate.of(2024, 1, 2))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported: class java.time.LocalDate");
        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(
                JavaOps.INSTANCE, Map.of("day", LocalDate.of(2024, 1, 2))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mergesAndReportsWrongShapes() {
        JavaOps ops = JavaOps.INSTANCE;
        Object map = Map.of("a", 1);

        assertThat(ops.mergeToMap(map, "b", 2).result()).contains(Map.of("a", 1, "b", 2));
        assertThat(ops.mergeToMap(map, Map.of("a", 3)).result()).contains(Map.of("a", 3));
        assertThat(ops.mergeToMap("x", Map.of()).error()).contains("Not a map: string");
        assertThat(ops.mergeToMap(map, 1, 2).error()).contains("Not a string: number");
        assertThat(ops.getStringValue(ops.empty()).error()).contains("Not a string: null");
        assertThat(ops.mergeToList(List.of(1), 2).result()).contains(List.of(1, 2));
        assertThat(ops.getNumberValue("x").error()).contains("Not a number: string");
        assertThat(ops.remove(map, "a")).isEqualTo(Map.of());
        assertThat(ops.get("x", "a")).isNull();
    }

    @Test
    void emptyStartsANewListOrMap() {
        JavaOps ops = JavaOps.INSTANCE;
        Map<String, Object> map = Map.of("a", 1);

        assertThat(ops.mergeToList(ops.empty(), 1).result()).contains(List.of(1));
        assertThat(ops.mergeToMap(ops.empty(), "a", 1).result()).contains(map);
        assertThat(ops.mergeToMap(ops.empty(), map).result()).contains(map);
        assertThat(ops.mergeToMap(map, ops.empty()).result()).contains(map);
    }

    @Test
    void anOldValueStaysUnchanged() {
        Map<String, Object> old = Map.of("theme", "dark");

        assertThat(JavaOps.INSTANCE.set(old, "zoom", 2)).isEqualTo(Map.of("theme", "dark", "zoom", 2));
        assertThat(old).isEqualTo(Map.of("theme", "dark"));
    }

    @Test
    void nullKeepsItsPlace() {
        JsonElement json = JsonParser.parseString("{\"author\":null}");

        Object data = JavaOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);

        assertThat(JavaOps.INSTANCE.get(data, "author")).isEqualTo(JavaOps.INSTANCE.empty());
        assertThat(GsonOps.INSTANCE.convertTo(JavaOps.INSTANCE, data)).isEqualTo(json);
    }

    @Test
    void worksWithARecordCodec() {
        Settings settings = new Settings("dark", 14, new Settings.Window(1280, 800), "de");

        Object data = Settings.CODEC.encodeStart(JavaOps.INSTANCE, settings)
                .getOrThrow(IllegalStateException::new);

        assertThat(Settings.CODEC.parse(JavaOps.INSTANCE, data).result()).contains(settings);
    }
}
