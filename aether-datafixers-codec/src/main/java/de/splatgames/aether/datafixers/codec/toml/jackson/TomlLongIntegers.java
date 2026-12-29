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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.io.IOContext;
import com.fasterxml.jackson.core.io.InputDecorator;
import com.fasterxml.jackson.core.util.JsonParserDelegate;
import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.deser.std.DelegatingDeserializer;
import com.fasterxml.jackson.databind.deser.std.JsonNodeDeserializer;
import com.fasterxml.jackson.databind.module.SimpleDeserializers;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TreeTraversingParser;
import com.fasterxml.jackson.databind.node.ValueNode;
import com.fasterxml.jackson.dataformat.toml.TomlFactory;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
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
 * Makes Jackson's TOML parser read integers with 19 or more digits correctly, and leaves every other value as it
 * is written.
 *
 * <p>The parser of Jackson reads such integers wrong, without an error: {@code 1234567890123456789}
 * becomes {@code 123456789}, and {@code -12345678901234567890} loses its sign. The parser and its factory
 * cannot be extended, so the text is changed before the parser sees it. Only the integers that it reads
 * wrong get another spelling:</p>
 * <ul>
 *   <li>A positive one that fits into a {@code long} is written as an octal number, which is the same
 *       integer in TOML</li>
 *   <li>A negative one gets {@value #MARKER_SCALE} zeros after a decimal point, because TOML has no other
 *       spelling for it</li>
 * </ul>
 *
 * <p>A decimal can be written that way in the file, too. So that no decimal is mistaken for a changed integer,
 * every decimal of that kind gets one zero more: the <em>marked</em> decimals are the negative whole numbers
 * with at least {@value #MIN_DIGITS} digits before the point and at least {@value #MARKER_SCALE} after it (see
 * {@link #isMarked(BigDecimal)}). When the tree is built, {@link Nodes} turns a marked decimal with exactly
 * {@value #MARKER_SCALE} digits after the point back into the integer, and takes the added zero away from every
 * other one. Changing the text and reading it back are inverse to each other, so every number of a valid
 * document reads as it is written, whatever digits it has:</p>
 * <pre>{@code
 * In the file                                  For Jackson                              In the tree
 * -1234567890123456789                         -1234567890123456789.000...0 (40 zeros)  -1234567890123456789
 * -1234567890123456789.000...0 (40 zeros)      -1234567890123456789.000...0 (41 zeros)  as in the file
 * -1234567890123456789.000...0 (41 zeros)      -1234567890123456789.000...0 (42 zeros)  as in the file
 * }</pre>
 *
 * <p>Keys, strings, comments, dates, other decimals and all other integers are left alone. A text without 19
 * digits in a row is passed on as it is, after one look at its characters.</p>
 *
 * <p>The tree is built after the parser has read the whole text, and nothing ties the tree to the text but the
 * thread. {@link Nodes} therefore changes a number only while {@link Reading} builds a tree from a parser that
 * {@link TomlFactory} made. Trees built in Java, such as with {@code valueToTree} or {@code put}, keep every
 * number as it is.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The class has no state and can be used from any thread. {@link Nodes} reads a flag of the current thread
 * that {@link Reading} sets while it builds a tree.</p>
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
     * The longest number the factory reads. The longest number Jackson reads by default can become this long when
     * it gets the marker and its sign, so that the changed spelling is never the reason for an error.
     */
    private static final int MAX_NUMBER_LENGTH = StreamReadConstraints.DEFAULT_MAX_NUM_LEN + MARKER.length() + 1;

    /**
     * Whether {@link Reading} builds a tree from a parser of {@link TomlFactory} on the current thread.
     */
    private static final ThreadLocal<Boolean> READING = new ThreadLocal<>();

    /**
     * Creates the decorator for the factory of a mapper.
     */
    TomlLongIntegers() {
        super();
    }

    /**
     * Creates a mapper that reads every number of a TOML document as it is written.
     *
     * <p>The mapper has the decorator, {@link Nodes}, {@link Reading} and keeps the trailing zeros of decimals.
     * Its {@link TomlMapper#copy() copy} has the same reading settings; its writing settings are those of the
     * factory.</p>
     *
     * @return a new mapper; never {@code null}
     */
    @NotNull
    static TomlMapper newMapper() {
        final TomlFactory factory = TomlFactory.builder()
                .inputDecorator(new TomlLongIntegers())
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNumberLength(MAX_NUMBER_LENGTH)
                        .maxNestingDepth(JacksonTomlOps.MAX_NESTING_DEPTH)
                        .build())
                .build();
        return Mapper.create(factory);
    }

    /**
     * Checks whether a decimal has the form that the decorator gives a negative integer: then it was changed by the
     * decorator, as an integer or as a decimal that got one zero more.
     *
     * @param value the decimal
     * @return {@code true} for a negative whole number with at least {@value #MIN_DIGITS} digits before the point
     *     and at least {@value #MARKER_SCALE} after it
     */
    static boolean isMarked(@NotNull final BigDecimal value) {
        return value.signum() < 0 && value.scale() >= MARKER_SCALE && value.precision() - value.scale() >= MIN_DIGITS
                && value.stripTrailingZeros().scale() <= 0;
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
                final String replacement = value ? replacement(text, position, end) : null;
                if (replacement != null) {
                    changed.append(text, copied, position).append(replacement);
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
     * Returns the spelling of a value that the parser is to read instead of the given one.
     *
     * <p>A value with more than {@link #MAX_NUMBER_LENGTH} digits is kept: the parser refuses it in any spelling, and
     * reading it as a {@link BigDecimal} would take time that grows with the square of its length.</p>
     *
     * @param text  the text
     * @param start the index of the first character of the value
     * @param end   the index after the last character of the value
     * @return the new spelling of a long integer or of a marked decimal; {@code null} to keep the value as it is
     */
    @Nullable
    private static String replacement(@NotNull final String text, final int start, final int end) {
        if (digits(text, start, end) > MAX_NUMBER_LENGTH) {
            return null; // Too long for the parser, which reports it
        }
        if (isLongInteger(text, start, end)) {
            return spelling(text.substring(start, end));
        }
        if (end - start < MIN_DIGITS + MARKER_SCALE || !isDecimal(text, start, end)) {
            return null; // A marked decimal has at least that many digits
        }
        final BigDecimal decimal;
        try {
            decimal = new BigDecimal(text.substring(start, end).replace("_", ""));
        } catch (final NumberFormatException e) {
            return null; // An exponent beyond the range of an int; the parser reports it
        }
        return isMarked(decimal) ? decimal.setScale(decimal.scale() + 1).toPlainString() : null;
    }

    /**
     * Counts the digits of a word.
     *
     * @param text  the text
     * @param start the index of the first character of the word
     * @param end   the index after the last character of the word
     * @return the number of characters from {@code 0} to {@code 9}
     */
    private static int digits(@NotNull final String text, final int start, final int end) {
        int digits = 0;
        for (int i = start; i < end; i++) {
            if (isDigit(text.charAt(i))) {
                digits++;
            }
        }
        return digits;
    }

    /**
     * Checks whether a word is a decimal as TOML defines it: a decimal integer followed by a fraction, an exponent
     * or both, with underscores only between digits. {@code inf} and {@code nan} are not decimals here.
     *
     * @param text  the text
     * @param start the index of the first character of the word
     * @param end   the index after the last character of the word
     * @return {@code true} for a valid decimal
     */
    private static boolean isDecimal(@NotNull final String text, final int start, final int end) {
        int position = start;
        if (text.charAt(position) == '-' || text.charAt(position) == '+') {
            position++;
        }
        if (position == end || !isDigit(text.charAt(position))) {
            return false;
        }
        position = text.charAt(position) == '0' ? position + 1 : endOfDigits(text, position, end);
        boolean decimal = false;
        if (position < end && text.charAt(position) == '.') {
            position = endOfDigits(text, position + 1, end);
            decimal = true;
        }
        if (position > 0 && position < end && (text.charAt(position) == 'e' || text.charAt(position) == 'E')) {
            position++;
            if (position < end && (text.charAt(position) == '-' || text.charAt(position) == '+')) {
                position++;
            }
            position = endOfDigits(text, position, end);
            decimal = true;
        }
        return decimal && position == end;
    }

    /**
     * Returns the end of digits that may have single underscores between them.
     *
     * @param text  the text
     * @param start the index of the first digit
     * @param end   the end of the word
     * @return the index after the last digit, or {@code -1} if there is no digit at the start
     */
    private static int endOfDigits(@NotNull final String text, final int start, final int end) {
        if (start >= end || !isDigit(text.charAt(start))) {
            return -1;
        }
        int position = start + 1;
        while (position < end) {
            if (isDigit(text.charAt(position))) {
                position++;
            } else if (text.charAt(position) == '_' && position + 1 < end && isDigit(text.charAt(position + 1))) {
                position += 2;
            } else {
                break;
            }
        }
        return position;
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
     * @return an octal number, a decimal with the marker, a spelling too long for the parser for an integer with more
     *     than {@link StreamReadConstraints#DEFAULT_MAX_NUM_LEN} digits, or {@code null} if Jackson can read the
     *     integer
     */
    @Nullable
    private static String spelling(@NotNull final String integer) {
        final String plain = integer.replace("_", "");
        final int digits = plain.charAt(0) == '-' || plain.charAt(0) == '+' ? plain.length() - 1 : plain.length();
        if (digits > StreamReadConstraints.DEFAULT_MAX_NUM_LEN) {
            // Longer than the parser reads, whatever the sign: a negative integer with the marker would be refused
            // anyway, so a positive one gets a spelling that the parser refuses in the same way
            return plain + MARKER + "0";
        }
        if (plain.charAt(0) == '-') {
            return plain + MARKER;
        }
        if (plain.length() > MIN_DIGITS + 1) {
            return null; // Too long for a long, even without the sign
        }
        final BigInteger value = new BigInteger(plain);
        return value.bitLength() < Long.SIZE ? "0o" + value.toString(8) : null;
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
     * The nodes of a mapper that reads with {@link TomlLongIntegers}: while {@link Reading} builds a tree, a marked
     * decimal is changed back to what the text says.
     */
    static final class Nodes extends JsonNodeFactory {

        /**
         * A mapper can be serialized, and this object is part of it.
         */
        @Serial
        private static final long serialVersionUID = 2L;

        /**
         * Creates the factory for a mapper.
         */
        Nodes() {
            super();
        }

        /**
         * {@inheritDoc}
         *
         * <p>While {@link Reading} builds a tree from TOML text, a {@linkplain #isMarked(BigDecimal) marked} decimal
         * with exactly {@value #MARKER_SCALE} digits after the point becomes the integer, and every other marked
         * decimal loses the zero that the decorator added. Every other number, and every number of a tree built
         * in Java, becomes the node of Jackson.</p>
         *
         * @param value the decimal, or {@code null}
         * @return an integer node for a changed integer, otherwise a node with the decimal of the text; never
         *     {@code null}
         */
        @NotNull
        @Override
        public ValueNode numberNode(@Nullable final BigDecimal value) {
            if (value == null || !Boolean.TRUE.equals(READING.get()) || !isMarked(value)) {
                return super.numberNode(value);
            }
            if (value.scale() == MARKER_SCALE) {
                final BigInteger integer = value.toBigIntegerExact();
                return integer.bitLength() < Long.SIZE ? numberNode(integer.longValue()) : numberNode(integer);
            }
            return super.numberNode(value.setScale(value.scale() - 1));
        }
    }

    /**
     * Builds a tree with {@link Nodes} switched on, if its parser was made by {@link TomlFactory}: then it read text
     * that the decorator changed. The factory hands out a {@link TreeTraversingParser} without a codec; Jackson
     * gives one with a codec for a tree built in Java, and other parsers for other sources.
     */
    static final class Reading extends DelegatingDeserializer {

        /**
         * A mapper can be serialized, and this object is part of it.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Creates the deserializer.
         *
         * @param delegate the deserializer of Jackson for the type of node
         */
        Reading(@NotNull final JsonDeserializer<?> delegate) {
            super(delegate);
        }

        /**
         * {@inheritDoc}
         *
         * @param delegate the deserializer to wrap
         * @return a new deserializer around it; never {@code null}
         */
        @NotNull
        @Override
        protected JsonDeserializer<?> newDelegatingInstance(@NotNull final JsonDeserializer<?> delegate) {
            return new Reading(delegate);
        }

        /**
         * {@inheritDoc}
         *
         * @param parser  the parser
         * @param context the context
         * @return the tree, as the deserializer of Jackson returns it
         * @throws IOException if the tree cannot be read
         */
        @Nullable
        @Override
        public Object deserialize(@NotNull final JsonParser parser, @NotNull final DeserializationContext context)
                throws IOException {
            if (!isTomlText(parser) || Boolean.TRUE.equals(READING.get())) {
                return super.deserialize(parser, context);
            }
            READING.set(Boolean.TRUE);
            try {
                return super.deserialize(parser, context);
            } finally {
                READING.remove();
            }
        }

        /**
         * {@inheritDoc}
         *
         * @param parser    the parser
         * @param context   the context
         * @param intoValue the tree to read into
         * @return the tree, as the deserializer of Jackson returns it
         * @throws IOException if the tree cannot be read
         */
        @Nullable
        @Override
        public Object deserialize(@NotNull final JsonParser parser, @NotNull final DeserializationContext context,
                                  @NotNull final Object intoValue) throws IOException {
            if (!isTomlText(parser) || Boolean.TRUE.equals(READING.get())) {
                return super.deserialize(parser, context, intoValue);
            }
            READING.set(Boolean.TRUE);
            try {
                return super.deserialize(parser, context, intoValue);
            } finally {
                READING.remove();
            }
        }

        /**
         * Checks whether a parser reads text that {@link TomlFactory} parsed, also behind a filter.
         *
         * @param parser the parser
         * @return {@code true} for a parser of the factory
         */
        private static boolean isTomlText(@NotNull final JsonParser parser) {
            JsonParser inner = parser;
            while (inner instanceof JsonParserDelegate delegate) {
                inner = delegate.delegate();
            }
            return inner instanceof TreeTraversingParser && inner.getCodec() == null;
        }
    }

    /**
     * Gives every tree type of a mapper the deserializer {@link Reading}.
     */
    private static final class Readers extends SimpleDeserializers {

        /**
         * A mapper can be serialized, and this object is part of it.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Creates the lookup.
         */
        private Readers() {
            super();
        }

        /**
         * {@inheritDoc}
         *
         * @param nodeType    the type of node
         * @param config      the configuration
         * @param description the description of the type
         * @return {@link Reading} around the deserializer that Jackson would use; never {@code null}
         */
        @NotNull
        @Override
        public JsonDeserializer<?> findTreeNodeDeserializer(@NotNull final Class<? extends JsonNode> nodeType,
                                                            @NotNull final DeserializationConfig config,
                                                            @NotNull final BeanDescription description) {
            return new Reading(JsonNodeDeserializer.getDeserializer(nodeType));
        }
    }

    /**
     * A mapper whose copy reads numbers the same way. The copy of a {@link TomlMapper} starts with the defaults of
     * Jackson and would lose {@link Nodes} and {@link Reading}.
     */
    private static final class Mapper extends TomlMapper {

        /**
         * A mapper can be serialized.
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Creates the mapper without its settings; {@link #create(TomlFactory)} adds them.
         *
         * @param factory the factory with the decorator
         */
        private Mapper(@NotNull final TomlFactory factory) {
            super(factory);
        }

        /**
         * Creates a mapper with the reading settings.
         *
         * @param factory the factory with the decorator
         * @return the mapper; never {@code null}
         */
        @NotNull
        private static Mapper create(@NotNull final TomlFactory factory) {
            final Mapper mapper = new Mapper(factory);
            mapper.setNodeFactory(new Nodes());
            mapper.configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false);
            final SimpleModule module = new SimpleModule("aether-toml-numbers");
            module.setDeserializers(new Readers());
            mapper.registerModule(module);
            return mapper;
        }

        /**
         * {@inheritDoc}
         *
         * <p>The copy reads every number as this mapper does. Its other settings are those of
         * {@link TomlMapper#copy()}.</p>
         *
         * @return a new mapper with a copy of the factory; never {@code null}
         */
        @NotNull
        @Override
        public TomlMapper copy() {
            return create(this.tokenStreamFactory().copy());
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
