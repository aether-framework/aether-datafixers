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
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CodecSamplesTest {

    @Test
    void readsAndWritesTheRecord() {
        Settings settings = Settings.CODEC.parse(data("howto/record.json"))
                .getOrThrow(IllegalArgumentException::new);

        assertThat(settings)
                .isEqualTo(new Settings("dark", 14, new Settings.Window(1280, 800), "en"));
        assertThat(ReadSettings.write(settings))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/record-written.json")));
    }

    @Test
    void namesTheMissingField() throws Exception {
        assertThat(DocsFiles.output(() -> ReadSettings.print(data("howto/record-missing.json"))))
                .isEqualTo(DocsFiles.text("howto/result-output.txt"));
    }

    @Test
    void enumCodecRejectsAnUnknownName() {
        JsonElement dark = new JsonPrimitive("dark");

        assertThat(Theme.CODEC.parse(GsonOps.INSTANCE, dark).result()).contains(Theme.DARK);
        assertThat(Theme.CODEC.encodeStart(GsonOps.INSTANCE, Theme.DARK).result()).contains(dark);
        assertThat(Theme.CODEC.parse(GsonOps.INSTANCE, new JsonPrimitive("blue")).error())
                .contains("Unknown theme: blue");
    }

    private static Dynamic<?> data(String file) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(DocsFiles.text(file)));
    }
}
