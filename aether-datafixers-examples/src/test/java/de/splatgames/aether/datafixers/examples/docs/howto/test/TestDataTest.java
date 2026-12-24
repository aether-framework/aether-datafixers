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

package de.splatgames.aether.datafixers.examples.docs.howto.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsMigrations;
import de.splatgames.aether.datafixers.testkit.TestData;
import de.splatgames.aether.datafixers.testkit.harness.MigrationTester;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;

class TestDataTest {

    @Test
    void theBuilderMakesTheShownData() {
        assertThat(settings()).isEqualTo(new Dynamic<>(GsonOps.INSTANCE,
                JsonParser.parseString(DocsFiles.text("howto/test/built.json"))));
    }

    // @start region="howto-test-data-build"
    private static Dynamic<JsonElement> settings() {
        return TestData.gson().object()
                .put("fontSize", 14)
                .put("theme", new Dynamic<>(GsonOps.INSTANCE, JsonNull.INSTANCE))
                .putObject("window", window -> window
                        .put("width", 1280)
                        .put("height", 800))
                .putList("recent", recent -> recent
                        .addObject(entry -> entry
                                .put("kind", "file")
                                .put("file", "notes.md"))
                        .add("todo.md"))
                .build();
    }
    // @end

    // @start region="howto-test-data-text"
    private static Dynamic<JsonElement> parse(String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }

    @Test
    void keepsAListThatIsNoList() {
        Dynamic<JsonElement> old = parse("""
                {
                  "version": 3,
                  "recent": "notes.md"
                }
                """);

        assertThat(migrate(old, 3)).isEqualTo(old);
    }
    // @end

    // @start region="howto-test-data-values"
    @ParameterizedTest
    @ValueSource(strings = {"ON", "yes", "true", ""})
    void keepsAnUnknownAutoSaveValue(String value) {
        Dynamic<JsonElement> old = TestData.gson().object()
                .put("autoSave", value)
                .put("width", 1280)
                .put("height", 800)
                .build();

        assertThat(migrate(old, 2)).hasStringField("autoSave", value);
    }
    // @end

    // @start region="howto-test-data-known-values"
    @ParameterizedTest
    @CsvSource({"on, true", "off, false"})
    void turnsAutoSaveIntoABoolean(String value, boolean expected) {
        Dynamic<JsonElement> old = TestData.gson().object()
                .put("autoSave", value)
                .put("width", 1280)
                .put("height", 800)
                .build();

        assertThat(migrate(old, 2)).hasBooleanField("autoSave", expected);
    }
    // @end

    // @start region="howto-test-data-migrate"
    private static Dynamic<JsonElement> migrate(
            Dynamic<JsonElement> old, int version) {
        return MigrationTester.<JsonElement>forFixer(fixer())
                .forType(SettingsMigrations.SETTINGS)
                .withInput(old)
                .from(version)
                .to(SettingsMigrations.CURRENT)
                .migrate();
    }
    // @end

    private static DataFixer fixer() {
        SettingsMigrations migrations = new SettingsMigrations();
        migrations.registerSchemas(new SimpleSchemaRegistry());

        DataFixerBuilder fixes = new DataFixerBuilder(SettingsMigrations.CURRENT);
        migrations.registerFixes(fixes);
        return fixes.build();
    }
}
