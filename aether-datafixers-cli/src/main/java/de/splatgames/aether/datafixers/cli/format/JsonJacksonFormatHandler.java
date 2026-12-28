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

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.StringWriter;

/**
 * Format handler for JSON using the Jackson Databind library.
 *
 * <p>This handler provides JSON parsing and serialization capabilities using
 * {@link ObjectMapper} and integrates with Aether Datafixers via {@link JacksonJsonOps}.</p>
 *
 * <h2>Format Details</h2>
 * <ul>
 *   <li><b>Format ID:</b> {@code json-jackson}</li>
 *   <li><b>File Extensions:</b> {@code .json}</li>
 *   <li><b>Data Type:</b> {@link JsonNode}</li>
 * </ul>
 *
 * <h2>Features</h2>
 * <ul>
 *   <li>Compact serialization via {@link #serialize(JsonNode)}</li>
 *   <li>Pretty-printed serialization via {@link #serializePretty(JsonNode)}</li>
 *   <li>Decimals keep all their digits</li>
 *   <li>Robust error handling with descriptive messages</li>
 *   <li>Full Jackson feature set available for customization</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>This handler is thread-safe. The internal {@link ObjectMapper} instances are
 * configured once and can be safely shared across threads (ObjectMapper is thread-safe
 * after configuration).</p>
 *
 * <h2>When to Use</h2>
 * <p>Prefer this handler over {@link JsonGsonFormatHandler} when:</p>
 * <ul>
 *   <li>Your project already uses Jackson extensively</li>
 *   <li>You need advanced Jackson features (streaming, annotations, etc.)</li>
 *   <li>Performance is critical (Jackson is generally faster for large documents)</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see FormatHandler
 * @see JacksonJsonOps
 * @see JsonGsonFormatHandler
 * @since 0.3.0
 */
public class JsonJacksonFormatHandler implements FormatHandler<JsonNode> {

    /**
     * ObjectMapper instance for parsing and compact JSON serialization.
     *
     * <p>With {@link ExactDecimalParser} and {@link DecimalPointGenerator}, decimals keep all their
     * digits, trailing zeros included.</p>
     */
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    /**
     * ObjectMapper instance for pretty-printed JSON serialization.
     *
     * <p>A copy of {@link #MAPPER}, configured with {@link SerializationFeature#INDENT_OUTPUT} to
     * produce human-readable output with indentation.</p>
     */
    private static final ObjectMapper MAPPER_PRETTY = MAPPER.copy()
            .enable(SerializationFeature.INDENT_OUTPUT);

    /**
     * {@inheritDoc}
     *
     * @return {@code "json-jackson"}
     */
    @Override
    @NotNull
    public String formatId() {
        return "json-jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "JSON format using Jackson"}
     */
    @Override
    @NotNull
    public String description() {
        return "JSON format using Jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return an array containing {@code "json"}
     */
    @Override
    @NotNull
    public String[] fileExtensions() {
        return new String[]{"json"};
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link JacksonJsonOps#INSTANCE}
     */
    @Override
    @NotNull
    public DynamicOps<JsonNode> ops() {
        return JacksonJsonOps.INSTANCE;
    }

    /**
     * Parses a JSON string into a {@link JsonNode}.
     *
     * <p>This method validates the input and provides descriptive error messages:</p>
     * <ul>
     *   <li>Empty or whitespace-only content throws {@link FormatParseException}</li>
     *   <li>JSON that parses to null throws {@link FormatParseException}</li>
     *   <li>A second value, or other content after the first one, throws {@link FormatParseException},
     *       because it would be lost</li>
     *   <li>Invalid JSON syntax, or a number that Java cannot hold, is wrapped in
     *       {@link FormatParseException}</li>
     * </ul>
     *
     * @param content the JSON string to parse, must not be {@code null}
     * @return the parsed {@link JsonNode}, never {@code null}
     * @throws FormatParseException if the content is empty, parses to null,
     *                              or contains invalid JSON syntax
     */
    @Override
    @NotNull
    public JsonNode parse(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        if (content.isBlank()) {
            throw new FormatParseException("Cannot parse empty or whitespace-only content");
        }
        try (JsonParser parser = new ExactDecimalParser(MAPPER.createParser(content))) {
            final JsonNode result = MAPPER.readTree(parser);
            if (result == null || result.isNull()) {
                throw new FormatParseException("JSON parsed to null");
            }
            if (parser.nextToken() != null) {
                throw new FormatParseException("JSON has content after the first value");
            }
            return result;
        } catch (final IOException | NumberFormatException e) {
            throw new FormatParseException("Failed to parse JSON: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a compact JSON string.
     *
     * <p>The output contains no unnecessary whitespace, making it suitable
     * for storage and transmission where size matters.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the compact JSON string representation
     * @throws RuntimeException if serialization fails (should not happen with valid JsonNode)
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            return write(MAPPER, data);
        } catch (final IOException e) {
            throw new RuntimeException("Failed to serialize JSON", e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a pretty-printed JSON string.
     *
     * <p>The output is formatted with indentation and line breaks for
     * human readability. Data nested deeper than {@link #MAX_INDENTED_DEPTH} levels is
     * written in the compact form.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the formatted JSON string representation
     * @throws RuntimeException if serialization fails (should not happen with valid JsonNode)
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            return write(Nesting.deeperThan(data, MAX_INDENTED_DEPTH) ? MAPPER : MAPPER_PRETTY, data);
        } catch (final IOException e) {
            throw new RuntimeException("Failed to serialize JSON", e);
        }
    }

    /**
     * Writes data as JSON text.
     *
     * @param mapper the mapper with the settings for the text
     * @param data   the data to write
     * @return the JSON text
     * @throws IOException if the data cannot be written
     */
    @NotNull
    private static String write(@NotNull final ObjectMapper mapper,
                                @NotNull final JsonNode data) throws IOException {
        final StringWriter text = new StringWriter();
        try (JsonGenerator generator = new DecimalPointGenerator(mapper.createGenerator(text), false)) {
            mapper.writeValue(generator, data);
        }
        return text.toString();
    }
}
