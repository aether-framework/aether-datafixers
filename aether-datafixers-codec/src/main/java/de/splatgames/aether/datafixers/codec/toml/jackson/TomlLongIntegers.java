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

package de.splatgames.aether.datafixers.codec.toml.jackson;

import com.fasterxml.jackson.core.io.IOContext;
import com.fasterxml.jackson.core.io.InputDecorator;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ValueNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Serial;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.BitSet;

/**
 * Makes Jackson's TOML parser read integers with 19 or more digits correctly.
 *
 * <p>The parser of Jackson reads such integers wrong, without an error: {@code 1234567890123456789}
 * becomes {@code 123456789}, and {@code -12345678901234567890} loses its sign. The parser and its factory
 * cannot be extended, so the text is changed before the parser sees it. Only the integers that it reads
 * wrong get another spelling:</p>
 * <ul>
 *   <li>A positive one that fits into a {@code long} is written as an octal number, which is the same
 *       integer in TOML</li>
 *   <li>A negative one gets {@value #MARKER_SCALE} zeros after a decimal point, because TOML has no other
 *       spelling for it. {@link Nodes} turns the decimal back into an integer</li>
 * </ul>
 *
 * <p>Keys, strings, comments, dates, decimals and all other integers are left alone. A text without 19
 * digits in a row is passed on as it is, after one look at its characters.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The class has no state and can be used from any thread.</p>
 *
 * @author Erik Pförtner
 * @see JacksonTomlOps#INSTANCE
 * @since 1.0.0
 */
final class TomlLongIntegers extends InputDecorator {

    /**
     * A factory can be serialized, and this object is part of it.
     */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * The number of digits from which on Jackson reads an integer wrong.
     */
    private static final int MIN_DIGITS = 19;

    /**
     * The number of zeros after the decimal point that mark a decimal as an integer.
     */
    private static final int MARKER_SCALE = 40;

    /**
     * The text that marks a decimal as an integer.
     */
    private static final String MARKER = "." + "0".repeat(MARKER_SCALE);

    /**
     * Creates the decorator for the factory of a mapper.
     */
    TomlLongIntegers() {
        super();
    }

    /**
     * {@inheritDoc}
     *
     * @param context the context of the parser
     * @param input   the UTF-8 text
     * @return a stream with the changed text that closes the given one; never {@code null}
     */
    @NotNull
    @Override
    public InputStream decorate(@NotNull final IOContext context, @NotNull final InputStream input) {
        return new ChangedStream(input);
    }

    /**
     * {@inheritDoc}
     *
     * @param context the context of the parser
     * @param data    the array with the UTF-8 text
     * @param offset  the index of the first byte
     * @param length  the number of bytes
     * @return a stream with the changed text, or {@code null} if the bytes can be parsed as they are
     */
    @Nullable
    @Override
    public InputStream decorate(@NotNull final IOContext context,
                                @NotNull final byte @NotNull [] data,
                                final int offset,
                                final int length) {
        final String text = new String(data, offset, length, StandardCharsets.ISO_8859_1);
        final String changed = change(text);
        return changed.equals(text) ? null : new ByteArrayInputStream(changed.getBytes(StandardCharsets.ISO_8859_1));
    }

    /**
     * {@inheritDoc}
     *
     * @param context the context of the parser
     * @param input   the text
     * @return a reader with the changed text that closes the given one; never {@code null}
     */
    @NotNull
    @Override
    public Reader decorate(@NotNull final IOContext context, @NotNull final Reader input) {
        return new ChangedReader(input);
    }

    /**
     * Gives the integers that Jackson reads wrong another spelling.
     *
     * <p>All characters with a meaning in TOML are ASCII, so the text can also be UTF-8 with one
     * character per byte.</p>
     *
     * @param text a TOML document, valid or not
     * @return the document for the parser; the given text if there is nothing to change
     */
    @NotNull
    private static String change(@NotNull final String text) {
        if (!hasLongNumber(text)) {
            return text;
        }
        final StringBuilder changed = new StringBuilder(text.length() + MARKER.length());
        final BitSet arrays = new BitSet(); // For each open bracket: is it an array, or an inline table?
        int depth = 0;
        boolean value = false; // Is the next word a value, or a key?
        int copied = 0;
        int position = 0;
        while (position < text.length()) {
            final char c = text.charAt(position);
            if (isWord(c)) {
                final int end = endOfWord(text, position);
                if (value && isLongInteger(text, position, end)) {
                    changed.append(text, copied, position).append(spelling(text.substring(position, end)));
                    copied = end;
                }
                position = end;
                continue;
            }
            switch (c) {
                case '"', '\'' -> position = endOfString(text, position);
                case '#' -> position = endOfLine(text, position);
                case '=' -> value = true;
                case ',' -> value = depth > 0 && arrays.get(depth - 1);
                case '\n' -> value = value && depth > 0;
                case '[' -> {
                    if (value) { // Otherwise it starts the name of a table
                        arrays.set(depth++);
                    }
                }
                case '{' -> {
                    arrays.clear(depth++);
                    value = false;
                }
                case ']', '}' -> {
                    if (depth > 0) {
                        depth--;
                        value = true;
                    }
                }
                default -> {
                    // White space, or an error that the parser reports
                }
            }
            if (c != '"' && c != '\'' && c != '#') {
                position++;
            }
        }
        return changed.append(text, copied, text.length()).toString();
    }

    /**
     * Checks whether a text has so many digits in a row that it can contain an integer to change.
     *
     * @param text the text
     * @return {@code true} if there are {@value #MIN_DIGITS} digits with nothing but {@code _} between them
     */
    private static boolean hasLongNumber(@NotNull final String text) {
        int digits = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (isDigit(c)) {
                digits++;
                if (digits == MIN_DIGITS) {
                    return true;
                }
            } else if (c != '_') {
                digits = 0;
            }
        }
        return false;
    }

    /**
     * Checks whether a word is a decimal integer that Jackson can read wrong.
     *
     * @param text  the text
     * @param start the index of the first character of the word
     * @param end   the index after the last character of the word
     * @return {@code true} for a valid integer with at least {@value #MIN_DIGITS} digits
     */
    private static boolean isLongInteger(@NotNull final String text, final int start, final int end) {
        final char sign = text.charAt(start);
        final int first = sign == '-' || sign == '+' ? start + 1 : start;
        if (end - first < MIN_DIGITS || text.charAt(first) == '0') {
            return false;
        }
        int digits = 0;
        boolean afterDigit = false;
        for (int i = first; i < end; i++) {
            final char c = text.charAt(i);
            if (isDigit(c)) {
                digits++;
                afterDigit = true;
            } else if (c == '_' && afterDigit) {
                afterDigit = false;
            } else {
                return false;
            }
        }
        return afterDigit && digits >= MIN_DIGITS;
    }

    /**
     * Returns the spelling of an integer that Jackson reads correctly.
     *
     * @param integer a valid integer with at least {@value #MIN_DIGITS} digits
     * @return an octal number, a decimal with the marker, or the given text if Jackson can read it
     */
    @NotNull
    private static String spelling(@NotNull final String integer) {
        final String plain = integer.replace("_", "");
        if (plain.charAt(0) == '-') {
            return plain + MARKER;
        }
        if (plain.length() > MIN_DIGITS + 1) {
            return integer; // Too long for a long, even without the sign
        }
        final BigInteger value = new BigInteger(plain);
        return value.bitLength() < Long.SIZE ? "0o" + value.toString(8) : integer;
    }

    /**
     * Returns the end of the word that starts at a position.
     *
     * @param text  the text
     * @param start the index of the first character of the word
     * @return the index after its last character
     */
    private static int endOfWord(@NotNull final String text, final int start) {
        int end = start + 1;
        while (end < text.length() && isWord(text.charAt(end))) {
            end++;
        }
        return end;
    }

    /**
     * Returns the end of the line of a position.
     *
     * @param text  the text
     * @param start the position
     * @return the index of the line break, or the length of the text
     */
    private static int endOfLine(@NotNull final String text, final int start) {
        final int end = text.indexOf('\n', start);
        return end < 0 ? text.length() : end;
    }

    /**
     * Returns the end of the string that starts at a position.
     *
     * @param text  the text
     * @param start the index of the first quotation mark
     * @return the index after the last quotation mark; if there is none, the end of the line or of the text
     */
    private static int endOfString(@NotNull final String text, final int start) {
        final char quote = text.charAt(start);
        final String three = String.valueOf(quote).repeat(3);
        final boolean multiLine = text.startsWith(three, start);
        int position = multiLine ? start + 3 : start + 1;
        while (position < text.length()) {
            final char c = text.charAt(position);
            if (c == '\\' && quote == '"') {
                position++; // The next character is escaped
            } else if (multiLine && text.startsWith(three, position)) {
                return endOfQuotes(text, position + 3, quote);
            } else if (!multiLine && c == quote) {
                return position + 1;
            } else if (!multiLine && c == '\n') {
                return position;
            }
            position++;
        }
        return text.length();
    }

    /**
     * Returns the end of a multi-line string. Its last three quotation marks close it, and up to two more
     * before them belong to its text.
     *
     * @param text     the text
     * @param position the index after the first three quotation marks
     * @param quote    the quotation mark
     * @return the index after the last quotation mark
     */
    private static int endOfQuotes(@NotNull final String text, final int position, final char quote) {
        int end = position;
        while (end < text.length() && end < position + 2 && text.charAt(end) == quote) {
            end++;
        }
        return end;
    }

    /**
     * Checks for the characters of keys without quotation marks, numbers and dates.
     *
     * @param c the character
     * @return {@code true} if it can be part of a word
     */
    private static boolean isWord(final char c) {
        return isDigit(c) || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z'
                || c == '_' || c == '-' || c == '+' || c == '.' || c == ':';
    }

    /**
     * Checks for a digit.
     *
     * @param c the character
     * @return {@code true} for {@code 0} to {@code 9}
     */
    private static boolean isDigit(final char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * The nodes of a mapper that reads with {@link TomlLongIntegers}: a marked decimal is an integer.
     */
    static final class Nodes extends JsonNodeFactory {

        /**
         * A mapper can be serialized, and this object is part of it.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Creates the factory for a mapper.
         */
        Nodes() {
            super();
        }

        /**
         * {@inheritDoc}
         *
         * @param value the decimal, or {@code null}
         * @return an integer node for a marked decimal, otherwise the node of Jackson; never {@code null}
         */
        @NotNull
        @Override
        public ValueNode numberNode(@Nullable final BigDecimal value) {
            if (value != null && value.scale() == MARKER_SCALE && value.signum() < 0
                    && value.precision() >= MARKER_SCALE + MIN_DIGITS) {
                final BigInteger integer = value.toBigInteger();
                if (new BigDecimal(integer).compareTo(value) == 0) {
                    return integer.bitLength() < Long.SIZE ? numberNode(integer.longValue()) : numberNode(integer);
                }
            }
            return super.numberNode(value);
        }
    }

    /**
     * A stream that changes its text when the first byte is read.
     */
    private static final class ChangedStream extends FilterInputStream {

        /**
         * The stream with the text of the user.
         */
        private final InputStream source;

        /**
         * Whether the text was read and changed.
         */
        private boolean changed;

        /**
         * Creates the stream.
         *
         * @param source the stream with the text of the user
         */
        private ChangedStream(@NotNull final InputStream source) {
            super(source);
            this.source = source;
        }

        @Override
        public int read() throws IOException {
            load();
            return super.read();
        }

        @Override
        public int read(@NotNull final byte @NotNull [] buffer, final int offset, final int length) throws IOException {
            load();
            return super.read(buffer, offset, length);
        }

        @Override
        public void close() throws IOException {
            this.source.close();
        }

        /**
         * Reads and changes the text, if that was not done yet.
         *
         * @throws IOException if the text cannot be read
         */
        private void load() throws IOException {
            if (!this.changed) {
                final String text = new String(this.source.readAllBytes(), StandardCharsets.ISO_8859_1);
                this.in = new ByteArrayInputStream(change(text).getBytes(StandardCharsets.ISO_8859_1));
                this.changed = true;
            }
        }
    }

    /**
     * A reader that changes its text when the first character is read.
     */
    private static final class ChangedReader extends Reader {

        /**
         * The reader with the text of the user.
         */
        private final Reader source;

        /**
         * The changed text, or {@code null} as long as nothing was read.
         */
        @Nullable
        private Reader changed;

        /**
         * Creates the reader.
         *
         * @param source the reader with the text of the user
         */
        private ChangedReader(@NotNull final Reader source) {
            super();
            this.source = source;
        }

        @Override
        public int read(@NotNull final char @NotNull [] buffer, final int offset, final int length) throws IOException {
            if (this.changed == null) {
                final StringWriter text = new StringWriter();
                this.source.transferTo(text);
                this.changed = new StringReader(change(text.toString()));
            }
            return this.changed.read(buffer, offset, length);
        }

        @Override
        public void close() throws IOException {
            this.source.close();
        }
    }
}
