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

package de.splatgames.aether.datafixers.examples.docs.checks;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import org.assertj.core.api.Assertions;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;

class AssertionsTest {

    private static final Dynamic<JsonElement> SETTINGS = new Dynamic<>(
            GsonOps.INSTANCE, JsonParser.parseString(DocsFiles.text("checks/settings.json")));

    @Test
    void data() {
        Dynamic<JsonElement> settings = SETTINGS;
        // @start region="howto-assert-data"
        assertThat(settings)
                .isMap()
                .hasOnlyFields("theme", "fontSize", "zoom", "autoSave", "window",
                        "recent")
                .doesNotHaveField("colorScheme")
                .hasStringField("theme", "dark")
                .hasIntField("fontSize", 14)
                .hasDoubleField("zoom", 1.25, 0.001)
                .hasBooleanField("autoSave", true);
        // @end
    }

    @Test
    void nestedData() {
        Dynamic<JsonElement> settings = SETTINGS;
        // @start region="howto-assert-nested"
        assertThat(settings).field("window").hasIntField("width", 1280);
        assertThat(settings).atPath("window.size.height").hasIntValue(800);
        assertThat(settings).field("recent")
                .isList()
                .hasSize(2)
                .containsStringValues("notes.md", "todo.md");
        assertThat(settings).field("recent").atIndex(0).hasStringValue("notes.md");
        // @end
    }

    @Test
    void results() {
        // @start region="howto-assert-result"
        DataResult<Integer> size = Codecs.INT.parse(GsonOps.INSTANCE,
                new JsonPrimitive(14));
        assertThat(size).isSuccess().hasValue(14);

        DataResult<Integer> text = Codecs.INT.parse(
                GsonOps.INSTANCE, new JsonPrimitive("large"));
        assertThat(text).isError().hasErrorMessageContaining("Not a number");
        // @end
    }

    @Test
    void aWholeNumberHasToBeExact() {
        Dynamic<JsonElement> settings = json("{\"fontSize\":14.7,\"id\":14.0}");

        assertThat(settings).hasIntField("id", 14).hasLongField("id", 14L);
        messageOf(() -> assertThat(settings).hasIntField("fontSize", 14));
        messageOf(() -> assertThat(settings).hasLongField("fontSize", 14L));
        messageOf(() -> assertThat(settings).field("fontSize").hasIntValue(14));
        messageOf(() -> assertThat(settings).field("fontSize").hasLongValue(14L));
    }

    @Test
    void failureMessages() {
        String wrongValue = messageOf(() -> assertThat(SETTINGS).hasStringField("theme", "light"));
        String missingField = messageOf(
                () -> assertThat(SETTINGS).hasStringField("language", "en"));
        String wrongOutput = messageOf(() -> DataFixTester.forFix(new RenameTheme<JsonElement>())
                .withInput(json("{\"colorScheme\":\"dark\"}"))
                .forType("settings")
                .expectOutput(json("{\"theme\":\"light\"}"))
                .verify());

        Assertions.assertThat(wrongValue)
                .isEqualTo(DocsFiles.text("checks/failure-wrong-value.txt").stripTrailing());
        Assertions.assertThat(missingField)
                .isEqualTo(DocsFiles.text("checks/failure-missing-field.txt").stripTrailing());
        Assertions.assertThat(wrongOutput)
                .isEqualTo(DocsFiles.text("checks/failure-wrong-output.txt").stripTrailing());
    }

    private static Dynamic<JsonElement> json(String text) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(text));
    }

    private static String messageOf(ThrowableAssert.ThrowingCallable check) {
        return Assertions.catchThrowable(check).getMessage().replace("\r\n", "\n").strip();
    }
}
