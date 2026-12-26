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
import de.splatgames.aether.datafixers.cli.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feeds the format handlers with random text.
 *
 * <p>A handler either rejects a text with a {@link FormatParseException}, or it can write what it read, and reading
 * that again gives the same data, compared by value (see {@link Trees}: an int and a long of the same value are
 * equal, as {@code 00000000000000} and the {@code 0} written for it). Writing goes through {@link FormatHandler#serialize(Object, String, boolean)},
 * the method the commands call, in both the compact and the indented form.</p>
 *
 * <p>Two exceptions are part of the formats. XML cannot write an element with both text and attributes or child
 * elements, and the handler says so with an {@link IllegalArgumentException}. TOML writes an empty table, such as
 * the one a document with only a comment gives, as empty text, which no handler reads.</p>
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

    @FuzzTest(maxDuration = "30s")
    @DisplayName("yaml-snakeyaml")
    void yamlSnakeYaml(@NotNull final FuzzedDataProvider data) {
        assertStable(new YamlSnakeYamlFormatHandler(), data.consumeRemainingAsString());
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("yaml-jackson")
    void yamlJackson(@NotNull final FuzzedDataProvider data) {
        assertStable(new YamlJacksonFormatHandler(), data.consumeRemainingAsString());
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("toml-jackson")
    void tomlJackson(@NotNull final FuzzedDataProvider data) {
        assertStable(new TomlJacksonFormatHandler(), data.consumeRemainingAsString());
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("xml-jackson")
    void xmlJackson(@NotNull final FuzzedDataProvider data) {
        assertStable(new XmlJacksonFormatHandler(), data.consumeRemainingAsString());
    }

    private static <T> void assertStable(@NotNull final FormatHandler<T> handler, @NotNull final String text) {
        final T first;
        try {
            first = handler.parse(text);
        } catch (final FormatParseException expected) {
            return;
        }
        final String written;
        try {
            written = handler.serialize(first, text, false);
        } catch (final IllegalArgumentException refused) {
            assertThat(handler.formatId()).as("only XML refuses to write what it read").isEqualTo("xml-jackson");
            assertThat(refused).hasMessageStartingWith("An element with both text and attributes or child elements");
            return;
        }
        if (written.isEmpty()) {
            // TOML has no other text for an empty table, and the handlers refuse empty text
            assertThat(handler.formatId()).as("only TOML writes nothing").isEqualTo("toml-jackson");
            assertThat(handler.ops().isMap(first) && handler.ops().getMapEntries(first).result().orElseThrow()
                    .findAny().isEmpty()).as("only an empty table is written as nothing").isTrue();
            return;
        }
        final T second = handler.parse(written);

        final Object expected = Trees.canonical(handler.ops(), first);
        assertThat(Trees.canonical(handler.ops(), second)).as("read again after writing %s", written)
                .isEqualTo(expected);
        assertThat(handler.serialize(second, written, false)).isEqualTo(written);
        assertThat(Trees.canonical(handler.ops(), handler.parse(handler.serialize(first, text, true))))
                .isEqualTo(expected);
    }
}
