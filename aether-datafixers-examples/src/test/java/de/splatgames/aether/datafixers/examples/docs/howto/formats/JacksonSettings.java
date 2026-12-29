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

package de.splatgames.aether.datafixers.examples.docs.howto.formats;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;

import java.io.IOException;

/** Jackson JSON with a mapper of the application. */
public final class JacksonSettings {

    // @start region="howto-formats-jackson-mapper"
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private static final JacksonJsonOps OPS = new JacksonJsonOps(MAPPER);
    // @end

    // @start region="howto-formats-jackson-class"
    public static EditorSettings load(AetherDataFixer fixer, String text)
            throws IOException {
        TaggedDynamic old = new TaggedDynamic(new TypeReference("settings"),
                new Dynamic<>(OPS, MAPPER.readTree(text)));

        TaggedDynamic current = fixer.update(
                old, new DataVersion(1), new DataVersion(2));
        return MAPPER.treeToValue(
                (JsonNode) current.value().value(), EditorSettings.class);
    }

    public record EditorSettings(String theme, int fontSize) {
    }
    // @end

    static String rewrite(AetherDataFixer fixer, String text) throws IOException {
        TaggedDynamic old = new TaggedDynamic(new TypeReference("settings"),
                new Dynamic<>(OPS, MAPPER.readTree(text)));
        TaggedDynamic current = fixer.update(old, new DataVersion(1), new DataVersion(2));
        return MAPPER.writerWithDefaultPrettyPrinter()
                .writeValueAsString(current.value().value());
    }

    private JacksonSettings() {
    }
}
