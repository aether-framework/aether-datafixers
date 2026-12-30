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

import com.google.common.base.Preconditions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.PrintStream;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;

/**
 * Prepares text from files and their names for the terminal and for logs.
 *
 * <p>Names of files and the messages of parsers come from the files that the command-line tool reads, which can come
 * from anyone. A control character in them could move the cursor, erase a line, start a new line, or turn the
 * direction of the text, so that the output shows something that the tool did not write. This class writes each such
 * character as its code in the form {@code \}{@code uXXXX}, for example a carriage return as {@code \}{@code u000D}.
 * It does this for the characters of {@link Character#isISOControl(char)} (C0, DEL and C1), for U+2028 and U+2029,
 * which some programs take for line breaks, and for the controls of the direction of text: U+061C, U+200E, U+200F,
 * U+202A to U+202E, and U+2066 to U+2069. All other characters stay as they are.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class has no state and can be used from any thread.</p>
 *
 * <p><b>Internal:</b> used by the commands of this tool; no API.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@ApiStatus.Internal
public final class TerminalText {

    /**
     * Private constructor, this class has only static methods.
     */
    private TerminalText() {
        // Static methods only
    }

    /**
     * Returns the text of an object, such as a file name, a path or a message, with each control character written
     * as its code.
     *
     * <p>For example, the characters {@code a}, ESC, {@code [2K}, {@code b} and a line break are returned as the text
     * {@code a}, backslash, {@code u001B[2Kb}, backslash, {@code u000A}.</p>
     *
     * @param text the object; {@code null} is printed as {@code "null"}
     * @return the text of {@link String#valueOf(Object)} with each control character written as
     *         {@code \}{@code uXXXX}; the same string if it is a string without control characters; never
     *         {@code null}
     */
    @NotNull
    public static String neutralize(@Nullable final Object text) {
        final String value = String.valueOf(text);
        StringBuilder cleaned = null;
        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (isControl(c)) {
                if (cleaned == null) {
                    cleaned = new StringBuilder(value.length() + 16).append(value, 0, i);
                }
                cleaned.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
            } else if (cleaned != null) {
                cleaned.append(c);
            }
        }
        return cleaned != null ? cleaned.toString() : value;
    }

    /**
     * Prints a stack trace as {@link Throwable#printStackTrace(PrintStream)} prints it, with the messages of the
     * exception, its causes and its suppressed exceptions written as {@link #neutralize(Object)} writes them. The
     * messages of parsers can quote the file, and the messages of file errors name it.
     *
     * @param error  the exception, must not be {@code null}
     * @param stream the stream to print to, must not be {@code null}
     * @throws NullPointerException if {@code error} or {@code stream} is {@code null}
     */
    public static void printStackTrace(@NotNull final Throwable error, @NotNull final PrintStream stream) {
        Preconditions.checkNotNull(error, "error must not be null");
        Preconditions.checkNotNull(stream, "stream must not be null");
        final Set<Throwable> printed = Collections.newSetFromMap(new IdentityHashMap<>());
        print(error, stream, "", "", printed);
        stream.flush();
    }

    /**
     * Prints an exception, its frames, its suppressed exceptions and its causes, each once.
     *
     * @param error   the exception
     * @param stream  the stream to print to
     * @param caption the text before the first line, such as {@code "Suppressed: "}
     * @param prefix  the indentation of every line
     * @param printed the exceptions printed so far, by identity
     */
    private static void print(@NotNull final Throwable error, @NotNull final PrintStream stream,
                              @NotNull final String caption, @NotNull final String prefix,
                              @NotNull final Set<Throwable> printed) {
        Throwable current = error;
        String label = caption;
        while (current != null) {
            if (!printed.add(current)) {
                stream.println(prefix + label + "[CIRCULAR REFERENCE: " + neutralize(current) + "]");
                return;
            }
            stream.println(prefix + label + neutralize(current));
            for (final StackTraceElement element : current.getStackTrace()) {
                stream.println(prefix + "\tat " + element);
            }
            for (final Throwable suppressed : current.getSuppressed()) {
                print(suppressed, stream, "Suppressed: ", prefix + "\t", printed);
            }
            current = current.getCause();
            label = "Caused by: ";
        }
    }

    /**
     * Tells whether a character steers a terminal, breaks a line, or turns the direction of text.
     *
     * @param c the character
     * @return {@code true} if it is written as its code
     */
    private static boolean isControl(final char c) {
        return Character.isISOControl(c)
                || c == '\u2028' || c == '\u2029'
                || c == '\u061C' || c == '\u200E' || c == '\u200F'
                || c >= '\u202A' && c <= '\u202E'
                || c >= '\u2066' && c <= '\u2069';
    }
}
