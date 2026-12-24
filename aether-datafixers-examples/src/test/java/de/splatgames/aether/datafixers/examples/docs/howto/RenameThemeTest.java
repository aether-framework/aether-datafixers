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

package de.splatgames.aether.datafixers.examples.docs.howto;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.testkit.TestData;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import org.junit.jupiter.api.Test;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;

class RenameThemeTest {

    // @start region="howto-test-fix"
    @Test
    void renamesTheColorScheme() {
        Dynamic<JsonElement> old = TestData.gson().object()
                .put("colorScheme", "dark")
                .put("fontSize", 14)
                .build();
        Dynamic<JsonElement> expected = TestData.gson().object()
                .put("fontSize", 14)
                .put("theme", "dark")
                .build();

        DataFixTester.forFix(new RenameTheme<JsonElement>())
                .withInput(old)
                .forType("settings")
                .expectOutput(expected)
                .verify();
    }
    // @end

    // @start region="howto-test-assertions"
    @Test
    void keepsWhatItDoesNotKnow() {
        Dynamic<JsonElement> old = TestData.gson().object()
                .put("colorScheme", "dark")
                .putObject("window", window -> window.put("width", 1280))
                .putList("recent", recent -> recent.add("notes.md"))
                .build();

        Dynamic<JsonElement> current = DataFixTester.forFix(
                new RenameTheme<JsonElement>())
                .withInput(old)
                .forType("settings")
                .apply();

        assertThat(current)
                .hasOnlyFields("theme", "window", "recent")
                .hasStringField("theme", "dark");
        assertThat(current).field("window").hasIntField("width", 1280);
        assertThat(current).field("recent").hasSize(1)
                .containsStringValues("notes.md");
    }
    // @end
}
