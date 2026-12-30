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
 * Neutralizes control characters in text that the command-line tool prints to a terminal or a log, such as the names
 * of files.
 *
 * <p>The names of files come from whoever made the files, for example the author of a repository or an archive.
 * Printed as they are, a carriage return, a line break or an escape sequence in a name could erase or move lines on a
 * terminal and make up lines of output. Each such character is printed as {@code \}{@code uXXXX} with four hexadecimal
 * digits in upper case instead: the C0 controls U+0000 to U+001F, DEL U+007F, the C1 controls U+0080 to U+009F, the
 * line and paragraph separators U+2028 and U+2029, and the controls of the direction of text U+061C, U+200E, U+200F,
 * U+202A to U+202E and U+2066 to U+2069. All other characters stay as they are.</p>
 *
 * <p><b>Internal:</b> this class is no API of the command-line tool and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class has no state and can be used from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@ApiStatus.Internal
public final class TerminalText {

    private TerminalText() {
        // static methods only
    }

    /**
     * Returns a text with its control characters neutralized.
     *
     * <p>For example, a name of the characters {@code a}, ESC, {@code [2K}, {@code b} and a line break is returned
     * as the text {@code a}, backslash, {@code u001B[2Kb}, backslash, {@code u000A}.</p>
     *
     * @param text the text; {@code null} is printed as {@code "null"}
     * @return the text with each control character written as {@code \}{@code uXXXX}; never {@code null}
     */
    @NotNull
    public static String neutralize(@Nullable final Object text) {
        final String value = String.valueOf(text);
        int first = 0;
        while (first < value.length() && !isControl(value.charAt(first))) {
            first++;
        }
        if (first == value.length()) {
            return value;
        }
        final StringBuilder result = new StringBuilder(value.length() + 16).append(value, 0, first);
        for (int i = first; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (isControl(c)) {
                result.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    /**
     * Prints an exception with its causes and suppressed exceptions as {@link Throwable#printStackTrace()} does, but
     * with the text of each exception neutralized, as the message of an exception about a file holds its name.
     *
     * @param error  the exception; must not be {@code null}
     * @param stream the stream to print to; must not be {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static void printStackTrace(@NotNull final Throwable error, @NotNull final PrintStream stream) {
        Preconditions.checkNotNull(error, "error must not be null");
        Preconditions.checkNotNull(stream, "stream must not be null");
        final Set<Throwable> printed = Collections.newSetFromMap(new IdentityHashMap<>());
        print(error, stream, "", "", printed);
        stream.flush();
    }

    /**
     * Prints one exception, then its suppressed exceptions and its cause, without calling itself for a chain of
     * causes; suppressed exceptions are rare and printed by a call of their own.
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
     * Tells whether a character is neutralized.
     *
     * @param c the character
     * @return whether it is a control character as listed in the class description
     */
    private static boolean isControl(final char c) {
        return Character.isISOControl(c)
                || c == '\u2028' || c == '\u2029'
                || c == '\u061c' || c == '\u200e' || c == '\u200f'
                || c >= '\u202a' && c <= '\u202e'
                || c >= '\u2066' && c <= '\u2069';
    }
}
