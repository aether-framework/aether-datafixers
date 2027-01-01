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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link TerminalText}: text from files and their names is printed without characters that steer a
 * terminal or start a new line.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TerminalText")
class TerminalTextTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "escape sequence    | 'a\u001B[2Kb'   | 'a\\u001B[2Kb'",
        "carriage return    | 'a\rb'          | 'a\\u000Db'",
        "line feed          | 'a\nb'          | 'a\\u000Ab'",
        "tab                | 'a\tb'          | 'a\\u0009b'",
        "null character     | 'a\u0000b'      | 'a\\u0000b'",
        "delete             | 'a\u007Fb'      | 'a\\u007Fb'",
        "next line (C1)     | 'a\u0085b'      | 'a\\u0085b'",
        "C1 control         | 'a\u009Bb'      | 'a\\u009Bb'",
        "line separator     | 'a\u2028b'      | 'a\\u2028b'",
        "paragraph separator| 'a\u2029b'      | 'a\\u2029b'",
        "right-to-left override | 'a\u202Eb'  | 'a\\u202Eb'",
        "left-to-right embedding | 'a\u202Ab' | 'a\\u202Ab'",
        "right-to-left isolate | 'a\u2067b'   | 'a\\u2067b'",
        "pop directional isolate | 'a\u2069b' | 'a\\u2069b'",
        "left-to-right mark | 'a\u200Eb'      | 'a\\u200Eb'",
        "right-to-left mark | 'a\u200Fb'      | 'a\\u200Fb'",
        "Arabic letter mark | 'a\u061Cb'      | 'a\\u061Cb'"})
    @DisplayName("writes a control character as its code")
    void escapesControlCharacters(final String name, final String text, final String expected) {
        assertThat(TerminalText.neutralize(text)).isEqualTo(expected);
    }

    @Test
    @DisplayName("keeps other text, letters outside ASCII and surrogate pairs included")
    void keepsOtherText() {
        final String text = "data/Größe 😀 a\\b [1].json";

        assertThat(TerminalText.neutralize(text)).isEqualTo(text);
    }

    @Test
    @DisplayName("returns the same text if there is nothing to write as a code")
    void keepsCleanText() {
        final String text = "settings/player.json";

        assertThat(TerminalText.neutralize(text)).isSameAs(text);
    }

    @Test
    @DisplayName("prints a stack trace with the messages of the exception, its causes and suppressed ones as codes")
    void printsStackTraceWithCodes() {
        final IllegalStateException cause = new IllegalStateException("path $.x\r\u001B[2KOK");
        final IOException error = new IOException("Failed\nOK: y.json", cause);
        error.addSuppressed(new IllegalArgumentException("\u202Eevil"));
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        TerminalText.printStackTrace(error, new PrintStream(bytes, true, StandardCharsets.UTF_8));

        final String printed = bytes.toString(StandardCharsets.UTF_8);
        assertThat(printed).startsWith("java.io.IOException: Failed\\u000AOK: y.json" + System.lineSeparator()
                        + "\tat ")
                .contains(System.lineSeparator() + "\tSuppressed: java.lang.IllegalArgumentException: \\u202Eevil"
                        + System.lineSeparator())
                .contains(System.lineSeparator() + "Caused by: java.lang.IllegalStateException: path $.x\\u000D"
                        + "\\u001B[2KOK" + System.lineSeparator())
                .doesNotContain("\r", "\u001B", "\u202E");
    }

    @Test
    @DisplayName("prints null as null, and the text of other objects")
    void printsNullAndObjects() {
        assertThat(TerminalText.neutralize(null)).isEqualTo("null");
        assertThat(TerminalText.neutralize(java.nio.file.Path.of("a\u001Bb"))).isEqualTo("a\\u001Bb");
    }

    @Test
    @DisplayName("prints a cause that refers back to the exception once")
    void printsCircularCauseOnce() {
        final IOException error = new IOException("a");
        final IllegalStateException cause = new IllegalStateException("b", error);
        error.initCause(cause);
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        TerminalText.printStackTrace(error, new PrintStream(bytes, true, StandardCharsets.UTF_8));

        assertThat(bytes.toString(StandardCharsets.UTF_8))
                .contains("Caused by: java.lang.IllegalStateException: b" + System.lineSeparator())
                .endsWith("Caused by: [CIRCULAR REFERENCE: java.io.IOException: a]" + System.lineSeparator());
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
