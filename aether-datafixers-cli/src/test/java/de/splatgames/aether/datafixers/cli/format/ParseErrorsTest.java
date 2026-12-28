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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that the format handlers report a parse error with its kind and place, and without the content of the input.
 */
@DisplayName("Parse errors of the format handlers")
class ParseErrorsTest {

    static Stream<Arguments> inputs() {
        return Stream.of(
                Arguments.of(new JsonGsonFormatHandler(), "{\"SECRETTOKEN-abcdef\" 1}", "line"),
                Arguments.of(new JsonJacksonFormatHandler(), "{\"a\": SECRETTOKEN-abcdef}", "line"),
                Arguments.of(new YamlJacksonFormatHandler(), "a: [SECRETTOKEN\nb: {", "line"),
                Arguments.of(new YamlSnakeYamlFormatHandler(), "a: [SECRETTOKEN\nb: {", "line"),
                Arguments.of(new TomlJacksonFormatHandler(), "y = SECRETTOKEN" + "9".repeat(1001), "line"),
                Arguments.of(new TomlJacksonFormatHandler(), "y = 1" + "9".repeat(1000), "line"),
                Arguments.of(new XmlJacksonFormatHandler(), "<root><a>SECRETTOKEN</b></root>", "line"));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("inputs")
    @DisplayName("name the kind and the line, not the content")
    void noContent(final FormatHandler<?> handler, final String input, final String place) {
        assertThatThrownBy(() -> handler.parse(input))
                .isInstanceOf(FormatParseException.class)
                .hasMessageContaining(place)
                .hasMessageNotContaining("SECRET")
                .hasMessageNotContaining("99999999")
                .satisfies(e -> org.assertj.core.api.Assertions.assertThat(e.getMessage().length()).isLessThan(300));
    }
}
