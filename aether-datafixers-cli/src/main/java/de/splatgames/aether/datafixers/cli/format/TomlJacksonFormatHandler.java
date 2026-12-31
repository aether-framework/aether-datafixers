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
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.toml.TomlFactory;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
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
 * <h2>Thread Safety</h2>
 * <p>This handler is thread-safe. The internal {@link TomlMapper} instances are
 * configured once and can be safely shared across threads (TomlMapper is thread-safe
 * after configuration).</p>
 *
 * <h2>TOML-Specific Considerations</h2>
 * <p>TOML has some structural requirements that differ from JSON and YAML:</p>
 * <ul>
 *   <li>Root element must be a table (object), not an array or primitive</li>
 *   <li>Arrays can only contain elements of the same type</li>
 *   <li>Null values are not supported in TOML specification</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see FormatHandler
 * @see JacksonTomlOps
 * @since 0.5.0
 */
public class TomlJacksonFormatHandler implements FormatHandler<JsonNode> {

    /**
     * The deepest nesting of arrays and tables that is read: {@value}.
     *
     * <p>The TOML parser of Jackson calls itself for each level of arrays and inline tables, so a deeper document
     * could end with a {@link StackOverflowError} on a thread with a small stack.</p>
     */
    static final int MAX_NESTING_DEPTH = 256;

    /**
     * TomlMapper instance for reading and for compact TOML serialization.
     *
     * <p>Uses the default Jackson TOML configuration and reads at most {@link #MAX_NESTING_DEPTH} levels.</p>
     */
    private static final TomlMapper MAPPER = new TomlMapper(TomlFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(MAX_NESTING_DEPTH).build())
            .build());

    /**
     * TomlMapper instance for pretty-printed TOML serialization.
     *
     * <p>Configured with {@link SerializationFeature#INDENT_OUTPUT} to produce
     * human-readable output with indentation.</p>
     */
    private static final TomlMapper MAPPER_PRETTY = TomlMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    /**
     * Refuses a tree whose tables and arrays are nested deeper than {@link #MAX_NESTING_DEPTH} levels, the root
     * table counted as one.
     *
     * <p>Jackson's parser counts dotted keys and table headers, such as {@code a.b.c = 1} or {@code [a.b.c]}, as
     * well only from the fix of CVE-2026-85278 (2.22.4, which the tool depends on, has it). The tree is counted here
     * as well, after reading, without recursion, so the limit also holds with an older Jackson; the writer of Jackson
     * calls itself for each level of the tree.</p>
     *
     * @param root the tree
     * @throws FormatParseException if it is nested too deep
     */
    static void checkDepth(@NotNull final JsonNode root) {
        final Deque<Iterator<JsonNode>> open = new ArrayDeque<>();
        open.push(root.elements());
        while (!open.isEmpty()) {
            final Iterator<JsonNode> children = open.peek();
            if (!children.hasNext()) {
                open.pop();
                continue;
            }
            final JsonNode child = children.next();
            if (child.isContainerNode()) {
                if (open.size() >= MAX_NESTING_DEPTH) {
                    throw new FormatParseException("Failed to parse TOML: tables and arrays exceed the maximum "
                            + "nesting depth of " + MAX_NESTING_DEPTH + " levels");
                }
                open.push(child.elements());
            }
        }
    }

    /**
     * The most characters that the dotted keys of nested tables may take up in a written document: {@value}.
     *
     * <p>Jackson writes a table inside a table as dotted keys, such as {@code a.b.c = 1}, and repeats the whole path
     * for each value. A deeply nested document would make an output that grows with its depth times its values, far
     * larger than the input; such a document is refused instead.</p>
     */
    static final long MAX_DOTTED_KEY_TEXT = 1L << 24;

    /**
     * Refuses a document whose dotted keys would take up more than {@link #MAX_DOTTED_KEY_TEXT} characters.
     *
     * <p>The values of arrays, and everything inside them, are written inline and add no path.</p>
     *
     * @param data the document
     * @throws RuntimeException if the dotted keys would be too long
     */
    static void checkDottedKeys(@NotNull final JsonNode data) {
        if (!data.isObject()) {
            return;
        }
        final Deque<Iterator<Map.Entry<String, JsonNode>>> open = new ArrayDeque<>();
        final Deque<Long> prefixes = new ArrayDeque<>();
        open.push(data.fields());
        prefixes.push(0L);
        long total = 0;
        while (!open.isEmpty()) {
            final Iterator<Map.Entry<String, JsonNode>> fields = open.peek();
            if (!fields.hasNext()) {
                open.pop();
                prefixes.pop();
                continue;
            }
            final Map.Entry<String, JsonNode> field = fields.next();
            final long path = prefixes.peek() + field.getKey().length() + 1;
            if (field.getValue().isObject()) {
                open.push(field.getValue().fields());
                prefixes.push(path);
            } else {
                total += path;
                if (total > MAX_DOTTED_KEY_TEXT) {
                    throw new RuntimeException("Failed to serialize TOML: the dotted keys of nested tables would take "
                            + "up more than " + MAX_DOTTED_KEY_TEXT + " characters");
                }
            }
        }
    }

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
     * <p>This method validates the input and provides descriptive error messages:</p>
     * <ul>
     *   <li>Empty or whitespace-only content throws {@link FormatParseException}</li>
     *   <li>TOML that parses to null throws {@link FormatParseException}</li>
     *   <li>Invalid TOML syntax is wrapped in {@link FormatParseException}</li>
     * </ul>
     *
     * @param content the TOML string to parse, must not be {@code null}
     * @return the parsed {@link JsonNode}, never {@code null}
     * @throws FormatParseException if the content is empty, parses to null,
     *                              or contains invalid TOML syntax
     */
    @Override
    @NotNull
    public JsonNode parse(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        if (content.isBlank()) {
            throw new FormatParseException("Cannot parse empty or whitespace-only content");
        }
        try {
            final JsonNode result = MAPPER.readTree(content);
            if (result == null || result.isNull()) {
                throw new FormatParseException("TOML parsed to null");
            }
            checkDepth(result);
            return result;
        } catch (final JsonProcessingException e) {
            throw new FormatParseException("Failed to parse TOML: " + ParseErrors.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a compact TOML string.
     *
     * <p>The output contains minimal whitespace, making it suitable
     * for storage and transmission where size matters.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the compact TOML string representation
     * @throws RuntimeException if serialization fails (e.g., due to TOML structural constraints)
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        checkDottedKeys(data);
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
     * @return the formatted TOML string representation
     * @throws RuntimeException if serialization fails (e.g., due to TOML structural constraints)
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        checkDottedKeys(data);
        try {
            return MAPPER_PRETTY.writeValueAsString(data);
        } catch (final JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize TOML", e);
        }
    }
}
