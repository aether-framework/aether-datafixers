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
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Messages of the command line about a file quote at most a short part of it: a parser message is shortened in the
 * middle, and the text of an element or a long number is named by its length.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Messages of the format handlers about the content of a file")
class FileContentMessagesTest {

    /** The prefix of the handler, the shortened parser message and the note of what was left out. */
    private static final int LONGEST = 40 + FormatParseException.MAX_CAUSE_MESSAGE_LENGTH + 40;

    @Test
    @DisplayName("a JSON token of the file is shortened, and the position stays")
    void jsonToken() {
        final String token = "SECRETTOKEN" + "a".repeat(5_000);

        assertThatThrownBy(() -> new JsonJacksonFormatHandler().parse("{\"a\": " + token + "}"))
                .isInstanceOf(FormatParseException.class)
                .satisfies(e -> assertThat(e.getMessage()).hasSizeLessThan(LONGEST).contains("line 1, column"));
    }

    @Test
    @DisplayName("a TOML number with too many digits is not quoted in full, and the position stays")
    void tomlDigits() {
        assertThatThrownBy(() -> new TomlJacksonFormatHandler().parse("y = " + "9".repeat(1_001) + "\n"))
                .isInstanceOf(FormatParseException.class)
                .satisfies(e -> assertThat(e.getMessage()).hasSizeLessThan(LONGEST)
                        .doesNotContain("9".repeat(200)));
    }

    @Test
    @DisplayName("a YAML decimal out of range is named by its length")
    void yamlDecimal() {
        final String digits = "1.0" + "1".repeat(400) + "e+9999999999";

        assertThatThrownBy(() -> new YamlSnakeYamlFormatHandler().parse("a: " + digits + "\n"))
                .isInstanceOf(FormatParseException.class)
                .hasMessage("Failed to parse YAML: Decimal out of range: a number of " + digits.length()
                        + " characters");
    }

    @Test
    @DisplayName("the text of an XML element with attributes is named by its length")
    void xmlText() {
        final XmlJacksonFormatHandler xml = new XmlJacksonFormatHandler();
        final var data = xml.parse("<root><a x=\"1\">SECRET-TEXT-1234</a></root>");

        assertThatThrownBy(() -> xml.serialize(data))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("(a text of 16 characters)")
                .hasMessageNotContaining("SECRET");
    }

    @Test
    @DisplayName("control characters that a parser takes from the file are written as their codes")
    void controlCharacters() {
        final String json = "{\"x\\r\\u001b[2K\\u202eOK\\n\": {\"y\":";

        assertThatThrownBy(() -> new JsonGsonFormatHandler().parse(json))
                .isInstanceOf(FormatParseException.class)
                .hasMessageEndingWith("path $.x\\u000D\\u001B[2K\\u202EOK\\u000A.y");
        assertThat(FormatParseException.describe(new IllegalStateException("a\u001B[1Ab\u0085")))
                .isEqualTo("a\\u001B[1Ab\\u0085");
    }

    @Test
    @DisplayName("describe keeps a short message and shortens a long one in the middle")
    void describe() {
        final String message = "start " + "x".repeat(10_000) + " end";

        assertThat(FormatParseException.describe(new IllegalStateException("short"))).isEqualTo("short");
        assertThat(FormatParseException.describe(new IllegalStateException(message)))
                .startsWith("start ").endsWith(" end").contains("characters left out")
                .hasSizeLessThan(FormatParseException.MAX_CAUSE_MESSAGE_LENGTH + 40);
        assertThat(FormatParseException.describe(new IllegalStateException())).isEqualTo("IllegalStateException");
    }
}
