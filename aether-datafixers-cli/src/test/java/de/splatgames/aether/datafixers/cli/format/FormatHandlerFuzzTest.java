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
import de.splatgames.aether.datafixers.cli.testsupport.DecimalTexts;
import de.splatgames.aether.datafixers.cli.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.math.BigDecimal;
import java.util.Objects;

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
 * the one a document with only a comment gives, as empty text, and reads empty text as an empty table.</p>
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

    @FuzzTest(maxDuration = "30s")
    @DisplayName("a decimal keeps its value in the formats that read numbers as numbers")
    void decimals(@NotNull final FuzzedDataProvider data) {
        final int format = data.consumeInt(0, 4);
        final String text = data.consumeRemainingAsString();
        switch (format) {
            case 0 -> assertDecimal(new JsonGsonFormatHandler(), "{\"n\": " + text + "}", text);
            case 1 -> assertDecimal(new JsonJacksonFormatHandler(), "{\"n\": " + text + "}", text);
            case 2 -> assertDecimal(new YamlSnakeYamlFormatHandler(), "n: " + text + "\n", text);
            case 3 -> assertDecimal(new YamlJacksonFormatHandler(), "n: " + text + "\n", text);
            default -> assertDecimal(new TomlJacksonFormatHandler(), "n = " + text + "\n", text);
        }
    }

    /**
     * Reads a document with one field {@code n}. If the text of the field is a decimal of the shared syntax that
     * Java can hold, the value read, and the value read after writing, is that decimal. Other texts only must not
     * throw anything but a {@link FormatParseException}, and must survive writing like any document.
     */
    private static <T> void assertDecimal(@NotNull final FormatHandler<T> handler, @NotNull final String document,
                                          @NotNull final String text) {
        final BigDecimal exact = exactDecimal(text);
        if (exact == null) {
            assertStable(handler, document);
            return;
        }
        final T tree = handler.parse(document);
        final Object expected = Trees.Num.of(exact);
        final T value = Objects.requireNonNull(handler.ops().get(tree, "n"), document);
        assertThat(Trees.canonical(handler.ops(), value)).as("%s: %s", handler.formatId(), text).isEqualTo(expected);
        final String written = handler.serialize(tree);
        final T back = Objects.requireNonNull(handler.ops().get(handler.parse(written), "n"), written);
        assertThat(Trees.canonical(handler.ops(), back)).as("%s: after writing %s", handler.formatId(), written)
                .isEqualTo(expected);
    }

    /**
     * Reads the text as a decimal of the shared syntax.
     *
     * @param text the text
     * @return the decimal, or {@code null} if the text is no such decimal, is longer than 200 characters, has an
     *         exponent beyond the range of {@link BigDecimal}, or is a zero with a minus sign, which
     *         {@link BigDecimal} cannot hold
     */
    @Nullable
    private static BigDecimal exactDecimal(@NotNull final String text) {
        if (text.length() > 200 || !DecimalTexts.isSharedDecimal(text)) {
            return null;
        }
        try {
            final BigDecimal exact = new BigDecimal(text);
            return exact.signum() == 0 && text.startsWith("-") ? null : exact;
        } catch (final NumberFormatException outOfRange) {
            return null;
        }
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
            // TOML has no other text for an empty table, and reads empty text as one
            assertThat(handler.formatId()).as("only TOML writes nothing").isEqualTo("toml-jackson");
            assertThat(handler.ops().isMap(first) && handler.ops().getMapEntries(first).result().orElseThrow()
                    .findAny().isEmpty()).as("only an empty table is written as nothing").isTrue();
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
