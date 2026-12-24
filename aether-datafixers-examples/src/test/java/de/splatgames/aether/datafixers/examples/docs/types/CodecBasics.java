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
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;

import java.util.List;

public final class CodecBasics {

    private CodecBasics() {
    }

    // @start region="howto-codec-basics"
    public static void main(String[] args) {
        Codec<List<String>> recent = Codecs.STRING.listOf();

        JsonElement json = recent.encodeStart(GsonOps.INSTANCE,
                List.of("notes.md", "todo.md"))
                .getOrThrow(IllegalStateException::new);
        System.out.println("Written: " + json);

        List<String> files = recent.parse(GsonOps.INSTANCE, json)
                .getOrThrow(IllegalArgumentException::new);
        System.out.println("Read: " + files);

        DataResult<Integer> wrong = Codecs.INT.parse(GsonOps.INSTANCE,
                new JsonPrimitive("large"));
        System.out.println("Error: " + wrong.error().orElseThrow());
    }
    // @end
}
