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

package de.splatgames.aether.datafixers.api.internal;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * The text of a data value in an error message.
 *
 * <p>A tree of a format library can hold any Java object, and printing it can fail. A message about such a value must
 * not turn an error result into an exception, so all messages that contain a value use this class.</p>
 *
 * <p>Messages of codecs and types use {@link #kindOf(DynamicOps, Object)}. The text of a value is as long as the
 * value, and a message about nested data would repeat it once per level.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are stateless and can be called from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class ValueText {

    /**
     * Private constructor, this class has only static methods.
     */
    private ValueText() {
        // Static methods only
    }

    /**
     * Returns the text of a value, or the name of its class if the value cannot be printed.
     *
     * @param value the value, must not be {@code null}
     * @return the text for a message, never {@code null}
     * @throws NullPointerException if {@code value} is {@code null}
     */
    @NotNull
    public static String of(@NotNull final Object value) {
        Preconditions.checkNotNull(value, "value must not be null");
        try {
            return String.valueOf(value);
        } catch (final RuntimeException e) {
            return "a value of " + value.getClass().getName();
        }
    }

    /**
     * Returns the kind of a value for a message, without its content.
     *
     * @param ops   the operations of the value's format, must not be {@code null}
     * @param value the value, must not be {@code null}
     * @param <T>   the type of the value
     * @return {@code "an object"}, {@code "a list"}, {@code "a boolean"}, {@code "a number"}, {@code "a string"},
     *     {@code "null"} for {@link DynamicOps#empty()}, or {@code "a value of "} and the name of its class, never
     *     {@code null}
     * @throws NullPointerException if an argument is {@code null}
     */
    @NotNull
    public static <T> String kindOf(@NotNull final DynamicOps<T> ops, @NotNull final T value) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (ops.isMap(value)) {
            return "an object";
        }
        if (ops.isList(value)) {
            return "a list";
        }
        if (ops.isBoolean(value)) {
            return "a boolean";
        }
        if (ops.isNumber(value)) {
            return "a number";
        }
        if (ops.isString(value)) {
            return "a string";
        }
        if (value.equals(ops.empty())) {
            return "null";
        }
        return "a value of " + value.getClass().getName();
    }

    /**
     * The most characters of a name from the data that {@link #quotedName(String)} writes.
     */
    private static final int MAX_NAME_LENGTH = 100;

    /**
     * Returns a name that can come from the data, such as the key of a map, in single quotes for a message that can
     * reach a log.
     *
     * <p>Each control character is written as its code in the form {@code \}{@code uXXXX}, so that the name cannot
     * start a new line or steer a terminal: the characters of {@link Character#isISOControl(char)}, U+2028, U+2029,
     * and the controls of the direction of text (U+061C, U+200E, U+200F, U+202A to U+202E, U+2066 to U+2069). A name
     * of more than 100 characters is cut after that many and followed by its length.</p>
     *
     * @param name the name, must not be {@code null}
     * @return the name in quotes, such as {@code 'x\}{@code u000D'}, or {@code 'abc...' (a name of 5000 characters)}
     * @throws NullPointerException if {@code name} is {@code null}
     */
    @NotNull
    public static String quotedName(@NotNull final String name) {
        Preconditions.checkNotNull(name, "name must not be null");
        int end = Math.min(name.length(), MAX_NAME_LENGTH);
        if (end < name.length() && Character.isHighSurrogate(name.charAt(end - 1))) {
            end--;
        }
        final StringBuilder text = new StringBuilder(end + 2).append('\'');
        for (int i = 0; i < end; i++) {
            final char c = name.charAt(i);
            if (isControl(c)) {
                text.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
            } else {
                text.append(c);
            }
        }
        if (end < name.length()) {
            return text.append("...' (a name of ").append(name.length()).append(" characters)").toString();
        }
        return text.append('\'').toString();
    }

    /**
     * Tells whether a character steers a terminal, breaks a line, or turns the direction of text.
     *
     * @param c the character
     * @return {@code true} if {@link #quotedName(String)} writes it as its code
     */
    private static boolean isControl(final char c) {
        return Character.isISOControl(c)
                || c == '\u2028' || c == '\u2029'
                || c == '\u061C' || c == '\u200E' || c == '\u200F'
                || c >= '\u202A' && c <= '\u202E'
                || c >= '\u2066' && c <= '\u2069';
    }
}
