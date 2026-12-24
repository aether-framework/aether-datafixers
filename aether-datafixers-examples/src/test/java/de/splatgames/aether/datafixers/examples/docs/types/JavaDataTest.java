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
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.Settings;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JavaDataTest {

    // @start region="howto-ops-use"
    @Test
    void migratesPlainJavaData() {
        Map<String, Object> old = Map.of("colorScheme", "dark", "fontSize", 14);

        Dynamic<Object> settings = new Dynamic<>(JavaOps.INSTANCE, old);
        Dynamic<Object> current = DataFixTester.forFix(new RenameTheme<>())
                .withInput(settings)
                .forType("settings")
                .apply();

        assertThat(current.value())
                .isEqualTo(Map.of("theme", "dark", "fontSize", 14));
    }
    // @end

    // @start region="howto-ops-round-trip"
    @Test
    void convertsToJsonAndBackWithoutLoss() {
        JsonElement json = JsonParser.parseString(
                DocsFiles.text("types/ops-data.json"));

        Object data = JavaOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);

        assertThat(GsonOps.INSTANCE.convertTo(JavaOps.INSTANCE, data))
                .isEqualTo(json);
    }
    // @end

    @Test
    void mergesAndReportsWrongShapes() {
        JavaOps ops = JavaOps.INSTANCE;
        Object map = Map.of("a", 1);

        assertThat(ops.mergeToMap(map, "b", 2).result()).contains(Map.of("a", 1, "b", 2));
        assertThat(ops.mergeToMap(map, Map.of("a", 3)).result()).contains(Map.of("a", 3));
        assertThat(ops.mergeToMap("x", Map.of()).error()).contains("Not a map: x");
        assertThat(ops.mergeToList(List.of(1), 2).result()).contains(List.of(1, 2));
        assertThat(ops.getNumberValue("x").error()).contains("Not a number: x");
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
