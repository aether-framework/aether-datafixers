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

package de.splatgames.aether.datafixers.cli.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the neutralization of control characters in printed text.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("TerminalText")
class TerminalTextTest {

    @ParameterizedTest(name = "U+{0}")
    @CsvSource({
            "0000, \\u0000", "0009, \\u0009", "000a, \\u000A", "000d, \\u000D", "001b, \\u001B", "001f, \\u001F",
            "007f, \\u007F", "0080, \\u0080", "009b, \\u009B", "009f, \\u009F", "061c, \\u061C", "200e, \\u200E",
            "200f, \\u200F", "2028, \\u2028", "2029, \\u2029", "202a, \\u202A", "202e, \\u202E", "2066, \\u2066",
            "2069, \\u2069"})
    @DisplayName("writes each control character as a backslash, u and four hexadecimal digits")
    void neutralizesControlCharacters(final String hex, final String expected) {
        final String text = "a" + (char) Integer.parseInt(hex, 16) + "b";

        assertThat(TerminalText.neutralize(text)).isEqualTo("a" + expected + "b");
    }

    @Test
    @DisplayName("keeps other characters, surrogate pairs, combining marks, backslashes and spaces as they are")
    void keepsOtherCharacters() {
        final String text = "Grüße/日本/😀/e\u0301/C:\\dir\\file name.json/\u00a0\u2027\u202f\u2070";

        assertThat(TerminalText.neutralize(text)).isSameAs(text);
    }

    @Test
    @DisplayName("neutralizes a whole escape sequence and line breaks, and prints null as null")
    void neutralizesSequence() {
        assertThat(TerminalText.neutralize("x\r\u001b[2K\u001b[1AOK: y\n"))
                .isEqualTo("x\\u000D\\u001B[2K\\u001B[1AOK: y\\u000A");
        assertThat(TerminalText.neutralize(null)).isEqualTo("null");
    }

    @Test
    @DisplayName("prints a stack trace with the messages of the exception and its causes neutralized")
    void printsStackTraceNeutralized() {
        final IOException cause = new NoSuchFileException("a\u001b[2K\nb");
        final IllegalStateException error = new IllegalStateException("outer\r", cause);
        error.addSuppressed(new IllegalArgumentException("s\u009b"));
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        TerminalText.printStackTrace(error, new PrintStream(bytes, true, StandardCharsets.UTF_8));

        final String printed = bytes.toString(StandardCharsets.UTF_8);
        assertThat(printed).startsWith("java.lang.IllegalStateException: outer\\u000D\n\tat ")
                .contains("\n\tSuppressed: java.lang.IllegalArgumentException: s\\u009B\n\t\tat ")
                .contains("\nCaused by: java.nio.file.NoSuchFileException: a\\u001B[2K\\u000Ab\n\tat ")
                .doesNotContain("\r", "\u001b", "\u009b");
    }

    @Test
    @DisplayName("printStackTrace rejects null")
    void printStackTraceRejectsNull() {
        final PrintStream stream = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);

        assertThatThrownBy(() -> TerminalText.printStackTrace(null, stream))
                .isInstanceOf(NullPointerException.class).hasMessage("error must not be null");
        assertThatThrownBy(() -> TerminalText.printStackTrace(new IOException(), null))
                .isInstanceOf(NullPointerException.class).hasMessage("stream must not be null");
    }
}
