/*
 * Copyright (c) 2025 Splatgames.de Software and Contributors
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
package de.splatgames.aether.datafixers.codec.toml.jackson;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.util.Iterator;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Fuzzes the reading of numbers by the mapper of {@link JacksonTomlOps#INSTANCE}, whose input decorator changes the
 * spelling of long integers and of decimals that look like them before Jackson parses the text.
 *
 * <p>Two oracles: a document built from the fuzzer's choices out of numbers of every spelling reads every number as
 * it is written, also after writing it again; and any text reads like it does with a plain {@link TomlMapper}: both
 * accept it or both reject it, and both trees are the same except for the values of integers, which the plain
 * mapper reads wrong from 19 digits on.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TOML numbers from fuzzed data")
class TomlNumbersFuzzTest {

    /** Longer text would only test the known limits of recursion. */
    private static final int MAX_LENGTH = 600;

    private static final TomlMapper MAPPER = JacksonTomlOps.INSTANCE.mapper();

    private static final TomlMapper PLAIN = TomlMapper.builder()
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES).build();

    @FuzzTest(maxDuration = "30s")
    @DisplayName("numbers of every spelling are read as they are written")
    void generatedNumbersReadAsWritten(@NotNull final FuzzedDataProvider data) {
        final TomlNumberSpellingPropertyTest.Document document = TomlNumberSpellingPropertyTest.Document
                .generate(bound -> data.consumeInt(0, bound - 1));
        final String problem = document.check(MAPPER, true);
        if (problem != null) {
            fail(problem + "\n--- text ---\n" + document.text());
        }
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("any text is read like Jackson reads it, except for the values of integers")
    void textReadsLikeJacksonExceptIntegers(@NotNull final FuzzedDataProvider data) {
        final String text = data.consumeString(MAX_LENGTH);
        final JsonNode plain = read(PLAIN, text);
        final JsonNode ours = read(MAPPER, text);
        if ((plain == null) != (ours == null)) {
            fail((ours == null ? "rejected" : "accepted") + " unlike Jackson: " + text);
        }
        if (plain != null && ours != null) {
            final String difference = difference(plain, ours, "$");
            if (difference != null) {
                fail(difference + " in " + text);
            }
        }
    }

    /** Returns the tree, or {@code null} if the mapper rejects the text in any way. */
    @Nullable
    private static JsonNode read(@NotNull final TomlMapper mapper, @NotNull final String text) {
        try {
            return mapper.readTree(text);
        } catch (final Exception e) { // Jackson itself throws more than JsonProcessingException for some text
            return null;
        }
    }

    /** Compares two trees; integers are equal whatever their value. */
    @Nullable
    private static String difference(@NotNull final JsonNode plain, @NotNull final JsonNode ours,
                                     @NotNull final String path) {
        if (plain.isIntegralNumber() && ours.isIntegralNumber()) {
            return null;
        }
        if (plain.isContainerNode() && plain.getNodeType() == ours.getNodeType() && plain.size() == ours.size()) {
            if (plain.isArray()) {
                for (int i = 0; i < plain.size(); i++) {
                    final String inner = difference(plain.get(i), ours.get(i), path + "[" + i + "]");
                    if (inner != null) {
                        return inner;
                    }
                }
                return null;
            }
            final Iterator<Map.Entry<String, JsonNode>> fields = plain.fields();
            while (fields.hasNext()) {
                final Map.Entry<String, JsonNode> field = fields.next();
                final JsonNode other = ours.get(field.getKey());
                if (other == null) {
                    return path + "." + field.getKey() + " is missing";
                }
                final String inner = difference(field.getValue(), other, path + "." + field.getKey());
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        return plain.equals(ours) ? null : path + ": Jackson reads " + plain + " (" + plain.getClass().getSimpleName()
                + "), the mapper " + ours + " (" + ours.getClass().getSimpleName() + ")";
    }
}
