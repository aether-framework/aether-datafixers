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

package de.splatgames.aether.datafixers.cli.format;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feeds the format handlers with random text.
 *
 * <p>A handler either rejects a text with a {@link FormatParseException}, or it can write what it read, and reading
 * that again gives the same data.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Format handlers with random text")
class FormatHandlerFuzzTest {

    @FuzzTest(maxDuration = "30s")
    @DisplayName("json-gson")
    void jsonGson(@NotNull final FuzzedDataProvider data) {
        assertStable(new JsonGsonFormatHandler(), data.consumeRemainingAsString());
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("json-jackson")
    void jsonJackson(@NotNull final FuzzedDataProvider data) {
        assertStable(new JsonJacksonFormatHandler(), data.consumeRemainingAsString());
    }

    private static <T> void assertStable(@NotNull final FormatHandler<T> handler, @NotNull final String text) {
        final T first;
        try {
            first = handler.parse(text);
        } catch (final FormatParseException expected) {
            return;
        }
        final String written = handler.serialize(first);
        final T second = handler.parse(written);

        assertThat(second).isEqualTo(first);
        assertThat(handler.serialize(second)).isEqualTo(written);
        assertThat(handler.parse(handler.serializePretty(first))).isEqualTo(first);
    }
}
