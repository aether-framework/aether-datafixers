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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

/**
 * Format handler for TOML using the Jackson Dataformat TOML library.
 *
 * <p>This handler provides TOML parsing and serialization capabilities using
 * {@link TomlMapper} and integrates with Aether Datafixers via {@link JacksonTomlOps}.</p>
 *
 * <h2>Format Details</h2>
 * <ul>
 *   <li><b>Format ID:</b> {@code toml-jackson}</li>
 *   <li><b>File Extensions:</b> {@code .toml}</li>
 *   <li><b>Data Type:</b> {@link JsonNode}</li>
 * </ul>
 *
 * <h2>Features</h2>
 * <ul>
 *   <li>TOML 1.0 specification compliant parsing and serialization</li>
 *   <li>Compact serialization via {@link #serialize(JsonNode)}</li>
 *   <li>Pretty-printed serialization via {@link #serializePretty(JsonNode)}</li>
 *   <li>Robust error handling with descriptive messages</li>
 *   <li>Full Jackson feature set available for TOML processing</li>
 * </ul>
 *
 * <h2>Length of the Output</h2>
 * <p>Jackson writes the full path of keys in front of every nested value, such as {@code a.b.c.x = 1}, also for data
 * that the input nests in tables or inline tables. Deeply nested data with many values can therefore make a text far
 * longer than the data. {@link #serialize(JsonNode, String, boolean)}, which the commands call, refuses to write more
 * than {@value #MAX_OUTPUT_GROWTH} times the length of the migrated data written as compact JSON, or
 * {@value #MIN_OUTPUT_LIMIT} characters for little data. Data that a fix adds counts as well, so a migration that adds
 * fields to many entries is written in full.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This handler is thread-safe. The internal {@link TomlMapper} instances are
 * configured once and can be safely shared across threads (TomlMapper is thread-safe
 * after configuration).</p>
 *
 * <h2>TOML-Specific Considerations</h2>
 * <p>TOML has some structural requirements that differ from JSON and YAML:</p>
 * <ul>
 *   <li>Root element must be a table (object), not an array or primitive</li>
 *   <li>An empty table is written as empty text, and empty text is read as an empty table</li>
 *   <li>Null values do not exist in TOML; writing one is an error</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see FormatHandler
 * @see JacksonTomlOps
 * @since 0.5.0
 */
public class TomlJacksonFormatHandler implements FormatHandler<JsonNode> {

    /**
     * TomlMapper instance for parsing and compact TOML serialization.
     *
     * <p>This is the mapper of {@link JacksonTomlOps#INSTANCE}, which keeps the digits of decimals and
     * writes only valid TOML.</p>
     */
    private static final TomlMapper MAPPER = JacksonTomlOps.INSTANCE.mapper();

    /**
     * Writer for pretty-printed TOML serialization.
     *
     * <p>It has the settings of {@link #MAPPER} and is configured with
     * {@link SerializationFeature#INDENT_OUTPUT} to produce human-readable output with indentation.</p>
     */
    private static final ObjectWriter WRITER_PRETTY = MAPPER.writer(SerializationFeature.INDENT_OUTPUT);

    /**
     * How many times the length of the migrated data, written as compact JSON, the written text of
     * {@link #serialize(JsonNode, String, boolean)} may have: {@value}. A longer text is refused.
     *
     * @since 1.0.0
     */
    public static final int MAX_OUTPUT_GROWTH = 16;

    /**
     * The characters that {@link #serialize(JsonNode, String, boolean)} may always write, also for little data:
     * {@value}.
     *
     * @since 1.0.0
     */
    public static final int MIN_OUTPUT_LIMIT = 1_048_576;

    /**
     * {@inheritDoc}
     *
     * @return {@code "toml-jackson"}
     */
    @Override
    @NotNull
    public String formatId() {
        return "toml-jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "TOML format using Jackson"}
     */
    @Override
    @NotNull
    public String description() {
        return "TOML format using Jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return an array containing {@code "toml"}
     */
    @Override
    @NotNull
    public String[] fileExtensions() {
        return new String[]{"toml"};
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link JacksonTomlOps#INSTANCE}
     */
    @Override
    @NotNull
    public DynamicOps<JsonNode> ops() {
        return JacksonTomlOps.INSTANCE;
    }

    /**
     * Parses a TOML string into a {@link JsonNode}.
     *
     * <p>An empty text, or one with only spaces, tabs, line breaks and comments, is a valid TOML document: an
     * empty table. It is read as an empty {@link com.fasterxml.jackson.databind.node.ObjectNode}, which is also
     * what {@link #serialize(JsonNode)} writes as empty text, so a file without fields can be read again. Unlike
     * the other formats, TOML therefore never reports {@code Cannot parse empty or whitespace-only content}.
     * Other blank characters, such as a form feed or U+2028, are no TOML and fail like any invalid syntax.</p>
     *
     * @param content the TOML string to parse, must not be {@code null}
     * @return the parsed {@link JsonNode}, an object; never {@code null}
     * @throws FormatParseException if the content is no valid TOML, such as {@code key = [invalid}
     */
    @Override
    @NotNull
    public JsonNode parse(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        try {
            final JsonNode result = MAPPER.readTree(content);
            if (result == null || result.isNull()) {
                throw new FormatParseException("TOML parsed to null");
            }
            return result;
        } catch (final JsonProcessingException e) {
            throw new FormatParseException("Failed to parse TOML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a compact TOML string.
     *
     * <p>The output contains minimal whitespace, making it suitable
     * for storage and transmission where size matters.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the compact TOML string representation; empty if the data has no fields
     * @throws RuntimeException if serialization fails (e.g., due to TOML structural constraints)
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            return MAPPER.writeValueAsString(data);
        } catch (final JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize TOML", e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a pretty-printed TOML string.
     *
     * <p>The output is formatted with proper TOML structure for human readability.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the formatted TOML string representation; empty if the data has no fields
     * @throws RuntimeException if serialization fails (e.g., due to TOML structural constraints)
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            return WRITER_PRETTY.writeValueAsString(data);
        } catch (final JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize TOML", e);
        }
    }

    /**
     * Serializes migrated data and refuses a text more than {@link #MAX_OUTPUT_GROWTH} times as long as the data
     * written as compact JSON, or longer than {@link #MIN_OUTPUT_LIMIT} characters if that is more.
     *
     * <p>TOML repeats the path of the keys in front of every nested value, so the text of deeply nested data with
     * many values grows with their number times their depth. The limit is measured on the migrated data, not on the
     * input, so that data which a fix added counts as well. The writer stops as soon as the text is too long.</p>
     *
     * @param data   the data to serialize, must not be {@code null}
     * @param source the text from which the data was parsed, must not be {@code null}; the limit does not use it
     * @param pretty whether to format the output for human readers; TOML is written the same way in both cases
     * @return the TOML text
     * @throws RuntimeException if the data cannot be written, or if the text would be too long
     * @since 1.0.0
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data, @NotNull final String source, final boolean pretty) {
        Preconditions.checkNotNull(data, "data must not be null");
        Preconditions.checkNotNull(source, "source must not be null");

        final long limit = Math.max(MIN_OUTPUT_LIMIT,
                Math.min(Long.MAX_VALUE / MAX_OUTPUT_GROWTH, compactLength(data)) * MAX_OUTPUT_GROWTH);
        final StringWriter text = new StringWriter();
        try {
            (pretty ? WRITER_PRETTY : MAPPER.writer()).writeValue(new LimitedWriter(text, limit), data);
        } catch (final IOException e) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof TooLongException) {
                    throw new RuntimeException("The TOML text would be more than " + MAX_OUTPUT_GROWTH
                            + " times as long as the data in compact JSON, because TOML writes the full path of"
                            + " every nested value; nest the data less deeply or use another format");
                }
            }
            throw new RuntimeException("Failed to serialize TOML", e);
        }
        return text.toString();
    }

    /**
     * Returns about the length of the data written as compact JSON: keys and texts with their quotes, numbers and
     * other values with their text, and one character for each bracket, colon and comma. Escape sequences are not
     * counted. The data is walked with a stack of its own.
     *
     * @param data the data
     * @return the length, at least 1
     */
    static long compactLength(@NotNull final JsonNode data) {
        final Deque<JsonNode> open = new ArrayDeque<>();
        open.push(data);
        long length = 0;
        while (!open.isEmpty()) {
            final JsonNode next = open.pop();
            if (next.isObject()) {
                length += 2;
                for (final Map.Entry<String, JsonNode> entry : next.properties()) {
                    length += entry.getKey().length() + 4; // Quotes, colon and comma
                    open.push(entry.getValue());
                }
            } else if (next.isArray()) {
                length += 2;
                for (final JsonNode element : next) {
                    length += 1;
                    open.push(element);
                }
            } else if (next.isTextual()) {
                length += next.textValue().length() + 2;
            } else {
                length += next.asText().length();
            }
        }
        return Math.max(1, length);
    }

    /**
     * Signals that a {@link LimitedWriter} reached its limit.
     */
    private static final class TooLongException extends IOException {

        private static final long serialVersionUID = 1L;

        /**
         * Creates the signal.
         */
        TooLongException() {
            super("The text is too long");
        }
    }

    /**
     * Passes characters to another writer up to a limit and throws {@link TooLongException} beyond it.
     */
    private static final class LimitedWriter extends Writer {

        /**
         * The writer that gets the characters.
         */
        private final Writer target;

        /**
         * The characters that may still be written.
         */
        private long left;

        /**
         * Creates a writer with a limit.
         *
         * @param target the writer that gets the characters
         * @param limit  the most characters
         */
        LimitedWriter(@NotNull final Writer target, final long limit) {
            this.target = target;
            this.left = limit;
        }

        @Override
        public void write(@NotNull final char @NotNull [] buffer, final int offset, final int length) throws IOException {
            if (length > this.left) {
                throw new TooLongException();
            }
            this.left -= length;
            this.target.write(buffer, offset, length);
        }

        @Override
        public void flush() throws IOException {
            this.target.flush();
        }

        @Override
        public void close() throws IOException {
            this.target.close();
        }
    }
}
