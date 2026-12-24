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

import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.examples.docs.howto.Theme;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ThemeCodecTest {

    // @start region="howto-typed-round-trip"
    @Test
    void everyThemeKeepsItsStoredName() {
        Map<String, Theme> names = Map.of(
                "light", Theme.LIGHT,
                "dark", Theme.DARK);

        assertThat(names.values()).containsExactlyInAnyOrder(Theme.values());
        names.forEach((name, theme) -> {
            JsonPrimitive stored = new JsonPrimitive(name);
            assertThat(Theme.CODEC.parse(GsonOps.INSTANCE, stored).result())
                    .contains(theme);
            assertThat(Theme.CODEC.encodeStart(GsonOps.INSTANCE, theme).result())
                    .contains(stored);
        });
    }
    // @end
}
