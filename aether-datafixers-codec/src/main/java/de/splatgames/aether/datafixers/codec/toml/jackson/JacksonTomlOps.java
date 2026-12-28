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

import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.base.Preconditions;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BigIntegerNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.FloatNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ShortNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.fasterxml.jackson.dataformat.toml.TomlWriteFeature;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.internal.JacksonScalars;
import de.splatgames.aether.datafixers.codec.internal.TreeCopy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * A {@link DynamicOps} implementation for Jackson's {@link JsonNode} using TOML format
 * via Jackson's {@link TomlMapper}.
 *
 * <p>This class provides format-agnostic data manipulation capabilities for Jackson's
 * TOML tree model, enabling the Aether Datafixers system to read, write, and transform
 * TOML data without coupling application code to Jackson-specific APIs. It serves as the
 * bridge between the abstract data fixer operations and Jackson's concrete TOML model.</p>
 *
 * <h2>Design Pattern</h2>
 * <p>This class provides both a singleton instance ({@link #INSTANCE}) and supports
 * custom instantiation via {@link #JacksonTomlOps(TomlMapper)}. The dual approach allows:</p>
 * <ul>
 *   <li>Simple usage via the singleton for default configuration</li>
 *   <li>Custom configuration when specific {@link TomlMapper} settings are required</li>
 *   <li>Flexibility for dependency injection frameworks requiring custom instances</li>
 * </ul>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Basic Encoding/Decoding</h3>
 * <pre>{@code
 * // Encode a value to TOML using a codec
 * DataResult<JsonNode> encoded = configCodec.encodeStart(JacksonTomlOps.INSTANCE, config);
 *
 * // Decode TOML to a typed value
 * DataResult<Config> decoded = configCodec.parse(JacksonTomlOps.INSTANCE, tomlNode);
 * }</pre>
 *
 * <h3>Creating Dynamic Wrappers</h3>
 * <pre>{@code
 * // Wrap existing TOML data for manipulation
 * Dynamic<JsonNode> dynamic = new Dynamic<>(JacksonTomlOps.INSTANCE, existingToml);
 *
 * // Access nested fields. getOrEmpty is safe if one is missing: get returns null then
 * Optional<String> title = dynamic.getOrEmpty("package").getOrEmpty("name").asString().result();
 *
 * // Transform data
 * Dynamic<JsonNode> updated = dynamic.set("version", dynamic.createString("2.0.0"));
 * }</pre>
 *
 * <h3>Using a Custom TomlMapper</h3>
 * <pre>{@code
 * // Create a custom TomlMapper with specific configuration
 * TomlMapper customMapper = TomlMapper.builder()
 *     .enable(TomlWriteFeature.FAIL_ON_NULL_WRITE)
 *     .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
 *     .build();
 * JacksonTomlOps customOps = new JacksonTomlOps(customMapper);
 *
 * // Use the custom ops for encoding
 * DataResult<JsonNode> result = myCodec.encodeStart(customOps, value);
 * }</pre>
 *
 * <h3>Format Conversion</h3>
 * <pre>{@code
 * // Convert from Gson JSON to Jackson TOML
 * JsonNode tomlNode = JacksonTomlOps.INSTANCE.convertTo(GsonOps.INSTANCE, gsonElement);
 *
 * // Convert from YAML to TOML
 * JsonNode fromYaml = JacksonTomlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, yamlData);
 * }</pre>
 *
 * <h2>TOML Format Limitations</h2>
 * <p>TOML has specific structural constraints that differ from JSON and other formats.
 * This implementation handles these constraints as follows:</p>
 *
 * <h3>Top-Level Must Be a Table</h3>
 * <p>TOML requires the root element to be a table (object). When serializing data to
 * TOML text format using the {@link TomlMapper}, ensure the root element is an
 * {@link ObjectNode}. The mapper of {@link #INSTANCE} fails for a primitive or array at
 * the root level.</p>
 *
 * <h3>No Native Null Support</h3>
 * <p>TOML has no null. {@link #empty()} returns {@link NullNode}, but it never gets into a table or
 * an array:</p>
 * <ul>
 *   <li>A map entry with null is left out by {@link #convertTo}, {@link #createMap(Stream)},
 *       {@link #set} and both {@code mergeToMap} methods. If the map already has the field, the field
 *       is removed</li>
 *   <li>Null in a list is an error, because leaving it out would move the other elements</li>
 *   <li>The mapper of {@link #INSTANCE} fails if a tree from elsewhere contains null</li>
 * </ul>
 *
 * <h3>Mixed Arrays</h3>
 * <p>An array can contain values of different types, as TOML 1.0 allows. Before TOML 1.0, all
 * elements had to be of the same type, so an old parser can reject a mixed array.</p>
 *
 * <h2>Type Mapping</h2>
 * <p>The following table shows how Java/abstract types map to Jackson TOML node types:</p>
 * <table class="striped">
 *   <caption>Type Mapping between Java and Jackson TOML Nodes</caption>
 *   <tr><th>Java Type</th><th>Jackson Node Type</th><th>TOML Type</th><th>Notes</th></tr>
 *   <tr><td>{@code boolean}</td><td>{@link BooleanNode}</td><td>Boolean</td><td>Native TOML type</td></tr>
 *   <tr><td>{@code int}</td><td>{@link IntNode}</td><td>Integer</td><td>Native TOML type</td></tr>
 *   <tr><td>{@code long}</td><td>{@link LongNode}</td><td>Integer</td><td>Native TOML type</td></tr>
 *   <tr><td>{@code float}</td><td>{@link FloatNode}</td><td>Float</td><td>Native TOML type</td></tr>
 *   <tr><td>{@code double}</td><td>{@link DoubleNode}</td><td>Float</td><td>Native TOML type</td></tr>
 *   <tr><td>{@code byte, short}</td><td>{@link ShortNode}</td><td>Integer</td><td>Stored as short internally</td></tr>
 *   <tr><td>{@code String}</td><td>{@link TextNode}</td><td>String</td><td>Native TOML type</td></tr>
 *   <tr><td>{@code List/Stream}</td><td>{@link ArrayNode}</td><td>Array</td><td>Can be mixed, cannot contain null</td></tr>
 *   <tr><td>{@code Map}</td><td>{@link ObjectNode}</td><td>Table</td><td>String keys only</td></tr>
 *   <tr><td>{@code null/empty}</td><td>{@link NullNode}</td><td>N/A</td><td>No TOML equivalent; never part of a table or array</td></tr>
 * </table>
 *
 * <h2>Immutability Contract</h2>
 * <p>The modification methods never change their arguments:</p>
 * <ul>
 *   <li>{@link #set(JsonNode, String, JsonNode)} and {@link #remove(JsonNode, String)} return a new object</li>
 *   <li>{@link #mergeToMap(JsonNode, JsonNode, JsonNode)} and
 *       {@link #mergeToMap(JsonNode, JsonNode)} return a new object</li>
 *   <li>{@link #mergeToList(JsonNode, JsonNode)} returns a new array</li>
 * </ul>
 * <p><b>Shared values.</b> The new object or array holds the values of the given one, not copies of them, as
 * {@code SnakeYamlOps} does. A change takes as long as the outer object has fields, however deep the values below
 * are. The value that a method puts in is copied, so that a value that is put into several documents is not shared
 * between them. Trees are not meant to be changed after they were passed to an adapter: change a result only after a
 * {@link #convertTo(de.splatgames.aether.datafixers.api.dynamic.DynamicOps, Object)} with this adapter, which copies
 * every level. {@link #createMap(Stream)} and {@link #createList(Stream)} do not copy: their result holds the given
 * objects.</p>
 *
 * <h2>Error Handling</h2>
 * <p>Operations that may fail return {@link DataResult} instead of throwing exceptions:</p>
 * <ul>
 *   <li>Type mismatches result in {@link DataResult#error(String)} with descriptive messages
 *       indicating the expected type and actual value</li>
 *   <li>Successful operations return {@link DataResult#success(Object)} containing the result</li>
 *   <li>Callers should check {@link DataResult#isSuccess()} or use
 *       {@link DataResult#result()} to access values safely</li>
 *   <li>Error messages name the kind of the value and not its content, for example {@code "Not a number: string"}</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Thread safety of this class depends on the underlying {@link TomlMapper}:</p>
 * <ul>
 *   <li>The {@link #INSTANCE} singleton is thread-safe for read operations after
 *       class initialization</li>
 *   <li>Custom instances are thread-safe if the provided {@link TomlMapper} is thread-safe
 *       (Jackson mappers are thread-safe after configuration for read operations)</li>
 *   <li>All operations are effectively stateless, operating only on input parameters</li>
 *   <li>The {@link JsonNodeFactory} obtained from the mapper is used for node creation,
 *       which is thread-safe</li>
 * </ul>
 *
 * <h2>Performance Considerations</h2>
 * <ul>
 *   <li>{@code set}, {@code remove} and the merge methods take time in the number of fields or elements of the outer
 *       object or array, plus the size of the value they put in; {@code convertTo} with this adapter copies every
 *       level</li>
 *   <li>Prefer batch modifications via {@link #createMap(Stream)} over repeated
 *       {@link #set} calls to minimize copy overhead</li>
 *   <li>Stream-based operations ({@link #getList}, {@link #getMapEntries}) are lazy
 *       and support short-circuiting for efficient partial traversal</li>
 *   <li>The {@link JsonNodeFactory} from the mapper is cached for efficient node creation</li>
 *   <li>Primitive creation methods use static factory methods (e.g., {@link IntNode#valueOf})
 *       which may employ caching for common values</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see DynamicOps
 * @see de.splatgames.aether.datafixers.api.dynamic.Dynamic
 * @see JsonNode
 * @see TomlMapper
 * @see DataResult
 * @since 0.4.0
 */
public final class JacksonTomlOps implements DynamicOps<JsonNode> {

    /**
     * The deepest nesting of lists and maps that {@link #convertTo(DynamicOps, Object)} follows: {@value}. A deeper
     * value is an {@link IllegalArgumentException} and not a {@link StackOverflowError}.
     *
     * @since 1.0.0
     */
    public static final int MAX_DEPTH = Conversions.MAX_DEPTH;

    /**
     * The deepest nesting of arrays and inline tables that the mapper of {@link #INSTANCE} reads from a TOML text:
     * {@value}. The table of the document counts as the first level, so a value of a top-level key can hold arrays
     * and inline tables nested 255 levels deep. A deeper document is refused with the exception of the parser.
     *
     * <p>Jackson's TOML parser reads nested arrays and inline tables by recursion, and its default limit of 1000
     * levels needs more stack than a thread with a small stack has. This limit leaves room for such a thread. It is
     * for reading text only; trees built in Java follow {@link #MAX_DEPTH}.</p>
     *
     * @since 1.0.0
     */
    public static final int MAX_NESTING_DEPTH = 256;

    /**
     * The most values that the copies of this class make again for arrays and objects that occur more than once in
     * their input: {@value}. A tree built in Java can hold one node in several places; each place after the first one
     * adds the values of the node. A copy that would make more values again, and an array or object that contains
     * itself, is an {@link IllegalArgumentException}, or an error result of the merge methods.
     *
     * @since 1.0.0
     */
    public static final int MAX_REPEATED_VALUES = Conversions.MAX_REPEATED_VALUES;

    /**
     * The most characters that the copies of this class make again for texts, numbers and binary values that occur
     * more than once in their input: {@value}. A tree built in Java can hold one node in several places; the copy
     * keeps one node for all of them, but a writer repeats its text at every place. Each place after the first one
     * adds the length of the text of the node, when that has at least {@link #MIN_COUNTED_TEXT} characters. A copy
     * that would repeat more is an {@link IllegalArgumentException}, or an error result of the merge methods.
     *
     * @since 1.0.0
     */
    public static final int MAX_REPEATED_TEXT = Conversions.MAX_REPEATED_TEXT;

    /**
     * The shortest text of a value that counts against {@link #MAX_REPEATED_TEXT}: {@value} characters. A shorter
     * value repeats at most this many characters at each of its places, and each place is a value of the input.
     *
     * @since 1.0.0
     */
    public static final int MIN_COUNTED_TEXT = Conversions.MIN_COUNTED_TEXT;

    /**
     * The singleton instance of {@code JacksonTomlOps} with a {@link TomlMapper} for exact round trips.
     *
     * <p>This instance should be used for standard TOML operations throughout the application
     * when no custom mapper configuration is required.</p>
     *
     * <p><b>Mapper Settings</b></p>
     * <p>The mapper of this instance differs from {@code new TomlMapper()}, so that a file can be
     * read, written and read again without a change of its numbers, booleans and strings. Dates and times
     * become strings when they are read, and the sign of {@code -0.0} is lost. The settings are:</p>
     * <ul>
     *   <li>Every number is read as it is written: integers with 19 or more digits, which Jackson reads wrong,
     *       and decimals with all their digits, such as
     *       {@code -1234567890123456789.0000000000000000000000000000000000000000}</li>
     *   <li>An integer may have up to 1000 digits, as in JSON with the defaults of Jackson, whatever its sign; a
     *       longer one is refused</li>
     *   <li>Arrays and inline tables may be nested up to {@link #MAX_NESTING_DEPTH} levels, the table of the
     *       document included</li>
     *   <li>Decimals keep their digits: {@code 2.0} is not written as {@code 2}, nor {@code 1.0e1} as
     *       {@code 10}</li>
     *   <li>{@code inf}, {@code -inf} and {@code nan} are written in the spelling of TOML</li>
     *   <li>An object without fields is written as an empty document</li>
     *   <li>Writing null is an error, and so is writing a list or a single value at the root</li>
     * </ul>
     * <p>The readers and writers of the mapper, such as {@code mapper().writer()}, have the same
     * settings. A copy reads every number the same way, but writes with the defaults of Jackson, because
     * {@link TomlMapper#copy()} starts with them.</p>
     *
     * <p>Read a file as {@link JsonNode} to get every number as written, also in a field of a tree type, or into
     * a class with typed fields. In a {@code Map<String, Object>} or a {@link BigDecimal} field, a negative
     * integer with 19 or more digits is a {@link BigDecimal} with the same value, and so is a negative whole
     * decimal with 19 or more digits before the point and 40 or more after it.</p>
     *
     * <p>Trees built in Java with the mapper, such as with {@code valueToTree} or
     * {@code createObjectNode().put(...)}, keep every number as it is.</p>
     *
     * <p>For custom {@link TomlMapper} configurations (e.g., custom date/time handling,
     * specific serialization features, or custom modules), create a new instance using
     * {@link #JacksonTomlOps(TomlMapper)}.</p>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Direct usage for creating nodes
     * JsonNode stringNode = JacksonTomlOps.INSTANCE.createString("hello");
     * JsonNode intNode = JacksonTomlOps.INSTANCE.createInt(42);
     *
     * // With Dynamic wrapper
     * Dynamic<JsonNode> dynamic = new Dynamic<>(JacksonTomlOps.INSTANCE, tomlNode);
     *
     * // With Codecs
     * DataResult<JsonNode> result = myCodec.encodeStart(JacksonTomlOps.INSTANCE, value);
     *
     * // Serialization to TOML string (using the mapper)
     * String tomlString = JacksonTomlOps.INSTANCE.mapper().writeValueAsString(objectNode);
     * }</pre>
     *
     * <p><strong>Thread Safety:</strong> This instance is thread-safe and can be safely
     * shared across multiple threads for concurrent operations.</p>
     */
    public static final JacksonTomlOps INSTANCE = new JacksonTomlOps(createMapper());

    /**
     * Creates the mapper of {@link #INSTANCE}.
     *
     * @return a mapper that writes valid TOML and keeps the digits of all numbers; never {@code null}
     */
    @NotNull
    private static TomlMapper createMapper() {
        final TomlMapper mapper = TomlLongIntegers.newMapper();
        mapper.enable(TomlWriteFeature.FAIL_ON_NULL_WRITE);
        mapper.setSerializerProvider(new TomlSerializerProvider());
        return mapper;
    }

    /**
     * The error for null in a list. Leaving it out would move the other elements.
     */
    private static final String NULL_IN_LIST = "TOML has no null, so a list cannot contain it";

    /**
     * The {@link TomlMapper} used for TOML-specific operations and node factory access.
     *
     * <p>This mapper is primarily used to obtain the {@link JsonNodeFactory} for creating
     * new nodes. It can also be accessed via {@link #mapper()} for direct TOML serialization
     * and deserialization operations outside the {@code DynamicOps} interface.</p>
     */
    private final TomlMapper mapper;

    /**
     * The {@link JsonNodeFactory} used for creating all {@link JsonNode} instances.
     *
     * <p>This factory is obtained from the {@link TomlMapper} during construction and
     * cached for efficient node creation. Using the mapper's factory ensures consistency
     * with any custom node factory configuration on the mapper.</p>
     */
    private final JsonNodeFactory nodeFactory;

    /**
     * Creates a new {@code JacksonTomlOps} with the specified {@link TomlMapper}.
     *
     * <p>The mapper's {@link JsonNodeFactory} will be extracted and used for creating
     * all nodes. This allows customization of node creation behavior and ensures
     * consistency with the mapper's configuration.</p>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Create with custom mapper configuration
     * TomlMapper customMapper = TomlMapper.builder()
     *     .enable(TomlWriteFeature.FAIL_ON_NULL_WRITE)
     *     .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
     *     .build();
     * JacksonTomlOps customOps = new JacksonTomlOps(customMapper);
     *
     * // Use the custom ops
     * DataResult<JsonNode> result = codec.encodeStart(customOps, value);
     *
     * // Access the mapper for direct serialization
     * String toml = customOps.mapper().writeValueAsString(result.result().get());
     * }</pre>
     *
     * @param mapper the TOML mapper to use for node factory access and optional direct
     *               serialization; must not be {@code null}
     */
    @SuppressFBWarnings(
            value = "EI_EXPOSE_REP2",
            justification = "TomlMapper is intentionally stored by reference to provide direct mapper access via mapper() method."
    )
    public JacksonTomlOps(@NotNull final TomlMapper mapper) {
        Preconditions.checkNotNull(mapper, "mapper must not be null");
        this.mapper = mapper;
        this.nodeFactory = mapper.getNodeFactory();
    }

    /**
     * Returns the {@link TomlMapper} used by this instance.
     *
     * <p>This method provides access to the underlying mapper for operations outside
     * the {@code DynamicOps} interface, such as:</p>
     * <ul>
     *   <li>Serializing {@link JsonNode} to TOML string format</li>
     *   <li>Deserializing TOML strings to {@link JsonNode}</li>
     *   <li>Reading TOML from files or streams</li>
     *   <li>Writing TOML to files or streams</li>
     * </ul>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Serialize to TOML string
     * String tomlString = JacksonTomlOps.INSTANCE.mapper().writeValueAsString(objectNode);
     *
     * // Deserialize from TOML string
     * JsonNode parsed = JacksonTomlOps.INSTANCE.mapper().readTree(tomlString);
     *
     * // Read from file
     * JsonNode fromFile = JacksonTomlOps.INSTANCE.mapper().readTree(new File("config.toml"));
     * }</pre>
     *
     * @return the TOML mapper used by this instance; never {@code null}
     */
    @NotNull
    @SuppressFBWarnings(
            value = "EI_EXPOSE_REP",
            justification = "TomlMapper exposure is intentional API design for serialization and parsing operations."
    )
    public TomlMapper mapper() {
        return this.mapper;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the null node singleton, which represents the absence of a value.
     * This is the canonical "empty" value for the Jackson format.</p>
     *
     * <p><strong>TOML Note:</strong> TOML has no null. A field that is set to this value is left
     * out, and a list cannot contain it.</p>
     *
     * <p><b>Use Cases</b></p>
     * <ul>
     *   <li>Representing absent optional values in the internal tree model</li>
     *   <li>Result of converting the null of another format</li>
     *   <li>Start value for {@code mergeToList} and {@code mergeToMap}, which treat it as empty</li>
     * </ul>
     *
     * @return {@link NullNode#getInstance()}, the singleton null node; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode empty() {
        return NullNode.getInstance();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a map/object structure.
     * In TOML terminology, this corresponds to a "table" which contains key-value
     * pairs where keys are always strings.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>Tables are the fundamental structured type in TOML. They can be defined
     * using bracket notation {@code [table]} or inline notation {@code {key = value}}.
     * In the Jackson tree model, both representations are stored as {@link ObjectNode}.</p>
     *
     * @param value the node to check; must not be {@code null}
     * @return {@code true} if the value is an {@link ObjectNode} (TOML table),
     *         {@code false} otherwise (including for {@link NullNode}, {@link ArrayNode},
     *         and primitive nodes)
     */
    @Override
    public boolean isMap(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isObject();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a list/array structure.
     * In TOML terminology, this corresponds to an "array" which contains an ordered
     * sequence of values.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML arrays can be defined using bracket notation {@code [1, 2, 3]} and
     * support both inline and multiline formats. Since TOML 1.0, an array can contain
     * values of different types.</p>
     *
     * @param value the node to check; must not be {@code null}
     * @return {@code true} if the value is an {@link ArrayNode} (TOML array),
     *         {@code false} otherwise (including for {@link NullNode}, {@link ObjectNode},
     *         and primitive nodes)
     */
    @Override
    public boolean isList(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isArray();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a string value.
     * In TOML, strings can be basic (with escapes), literal (no escapes),
     * or multiline variants of either.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML supports four string types:</p>
     * <ul>
     *   <li>Basic strings: {@code "hello\nworld"} (with escape sequences)</li>
     *   <li>Literal strings: {@code 'C:\path'} (no escapes, single quotes)</li>
     *   <li>Multiline basic: {@code """..."""}</li>
     *   <li>Multiline literal: {@code '''...'''}</li>
     * </ul>
     * <p>All are stored as {@link TextNode} in the Jackson tree model.</p>
     *
     * <p>A binary value counts as a string, because it can be read as Base64 text.</p>
     *
     * @param value the node to check; must not be {@code null}
     * @return {@code true} if the value is a {@link TextNode} (TOML string),
     *         {@code false} otherwise (including for numeric and boolean nodes)
     */
    @Override
    public boolean isString(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isTextual() || value.isBinary();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a numeric value.
     * In TOML, this includes both integers and floating-point numbers.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML distinguishes between integers and floats:</p>
     * <ul>
     *   <li>Integers: {@code 42}, {@code 0xDEADBEEF}, {@code 0o755}, {@code 0b1010}</li>
     *   <li>Floats: {@code 3.14}, {@code 5e+22}, {@code inf}, {@code nan}</li>
     * </ul>
     * <p>This method returns {@code true} for any numeric node type including
     * {@link IntNode}, {@link LongNode}, {@link FloatNode}, {@link DoubleNode},
     * and {@link ShortNode}.</p>
     *
     * @param value the node to check; must not be {@code null}
     * @return {@code true} if the value is a numeric node (TOML integer or float),
     *         {@code false} otherwise (including for string and boolean nodes)
     */
    @Override
    public boolean isNumber(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isNumber();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a boolean value.
     * TOML booleans are native types with lowercase literals.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML booleans must be lowercase: {@code true} or {@code false}.
     * The Jackson parser handles this automatically, storing the result
     * as a {@link BooleanNode}.</p>
     *
     * @param value the node to check; must not be {@code null}
     * @return {@code true} if the value is a {@link BooleanNode} (TOML boolean),
     *         {@code false} otherwise (including for string and numeric nodes)
     */
    @Override
    public boolean isBoolean(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isBoolean();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new text node from the given string value. The resulting
     * {@link TextNode} represents a TOML string value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>When serialized to TOML, the string will be written using appropriate
     * quoting based on content (basic or literal, single or multiline) as
     * determined by the {@link TomlMapper}'s configuration.</p>
     *
     * @param value the string value to wrap; must not be {@code null}
     * @return a new {@link TextNode} containing the string value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createString(@NotNull final String value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return TextNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new integer node from the given int value. The resulting
     * {@link IntNode} represents a TOML integer value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML integers support 64-bit signed values. When serialized, the
     * value will be written in decimal format by default. The mapper may
     * be configured to use underscores for readability (e.g., {@code 1_000_000}).</p>
     *
     * @param value the integer value to wrap
     * @return a new {@link IntNode} containing the integer value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createInt(final int value) {
        return IntNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new long node from the given long value. The resulting
     * {@link LongNode} represents a TOML integer value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML integers are 64-bit signed, so all Java long values are
     * representable. Very large values will be serialized without loss
     * of precision, unlike JSON which may have precision issues with
     * large numbers in some parsers.</p>
     *
     * @param value the long value to wrap
     * @return a new {@link LongNode} containing the long value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createLong(final long value) {
        return LongNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new float node from the given float value. The resulting
     * {@link FloatNode} represents a TOML float value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML floats follow IEEE 754 binary64 representation. Special values
     * are supported:</p>
     * <ul>
     *   <li>Positive infinity: {@code inf}</li>
     *   <li>Negative infinity: {@code -inf}</li>
     *   <li>Not a number: {@code nan}</li>
     * </ul>
     * <p>These special values are valid TOML, unlike in JSON.</p>
     *
     * @param value the float value to wrap
     * @return a new {@link FloatNode} containing the float value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createFloat(final float value) {
        return FloatNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new double node from the given double value. The resulting
     * {@link DoubleNode} represents a TOML float value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML floats follow IEEE 754 binary64 representation, which matches
     * Java's double precision. Special values ({@code inf}, {@code -inf},
     * {@code nan}) are valid TOML, and the mapper of {@link #INSTANCE} writes them.</p>
     *
     * @param value the double value to wrap
     * @return a new {@link DoubleNode} containing the double value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createDouble(final double value) {
        return DoubleNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new short node from the given byte value. The value is
     * widened to short for storage in a {@link ShortNode}.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML does not have a dedicated byte type. The value is stored as
     * a short internally and will be serialized as a regular TOML integer.
     * Type information may be lost during round-trips through TOML text
     * serialization.</p>
     *
     * @param value the byte value to wrap
     * @return a new {@link ShortNode} containing the byte value as a short;
     *         never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createByte(final byte value) {
        return ShortNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new short node from the given short value. The resulting
     * {@link ShortNode} represents a TOML integer value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML does not have a dedicated short type. The value will be
     * serialized as a regular TOML integer. Type information may be lost
     * during round-trips through TOML text serialization.</p>
     *
     * @param value the short value to wrap
     * @return a new {@link ShortNode} containing the short value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createShort(final short value) {
        return ShortNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new boolean node from the given boolean value. The resulting
     * {@link BooleanNode} represents a TOML boolean value.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML booleans are serialized as lowercase {@code true} or {@code false}.
     * Unlike JSON, TOML does not allow numeric representations (0/1) for booleans.</p>
     *
     * @param value the boolean value to wrap
     * @return a {@link BooleanNode} containing the boolean value; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createBoolean(final boolean value) {
        return BooleanNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new numeric node from the given {@link Number} value. This method
     * selects the appropriate node type based on the runtime type of the number.</p>
     *
     * <p><b>Type Selection</b></p>
     * <p>The following mapping is used based on the number's runtime type:</p>
     * <ul>
     *   <li>{@link Integer} -> {@link IntNode}</li>
     *   <li>{@link Long} -> {@link LongNode}</li>
     *   <li>{@link Float} -> {@link FloatNode}</li>
     *   <li>{@link Double} -> {@link DoubleNode}</li>
     *   <li>{@link Short} -> {@link ShortNode}</li>
     *   <li>{@link Byte} -> {@link ShortNode}</li>
     *   <li>{@link BigDecimal} -> {@link DecimalNode}, {@link BigInteger} ->
     *       {@link BigIntegerNode}, both with all digits</li>
     *   <li>Any other class is read from its text: without a decimal point and exponent it is an
     *       {@link IntNode}, {@link LongNode} or {@link BigIntegerNode}, whichever fits first,
     *       otherwise a {@link DoubleNode} or, if that would lose digits, a {@link DecimalNode}</li>
     * </ul>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML distinguishes between integers and floats but does not have
     * type-specific variants. The specific node type primarily affects internal
     * representation; serialization to TOML will produce appropriate integer
     * or float notation.</p>
     *
     * @param value the number value to wrap; must not be {@code null}
     * @return a numeric node appropriate for the number type; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createNumeric(@NotNull final Number value) {
        Preconditions.checkNotNull(value, "value must not be null");
        final Number number = Conversions.standardNumber(value);
        if (number instanceof Integer) {
            return IntNode.valueOf(number.intValue());
        }
        if (number instanceof Long) {
            return LongNode.valueOf(number.longValue());
        }
        if (number instanceof Float) {
            return FloatNode.valueOf(number.floatValue());
        }
        if (number instanceof Short || number instanceof Byte) {
            return ShortNode.valueOf(number.shortValue());
        }
        if (number instanceof BigDecimal decimal) {
            return DecimalNode.valueOf(decimal);
        }
        if (number instanceof BigInteger integer) {
            return BigIntegerNode.valueOf(integer);
        }
        return DoubleNode.valueOf(number.doubleValue());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the string value from a node. This operation succeeds only if
     * the input is a {@link TextNode}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link TextNode} (textual node)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link TextNode} (e.g., array, object, null, number, boolean)</li>
     * </ul>
     *
     * <p>The error message includes the actual node value for debugging purposes.</p>
     *
     * <p>A {@link com.fasterxml.jackson.databind.node.BinaryNode} is read as Base64 text.</p>
     *
     * @param input the node to extract the string from; must not be {@code null}
     * @return a {@link DataResult} containing the string value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<String> getStringValue(@NotNull final JsonNode input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isTextual() && !input.isBinary()) {
            return DataResult.error("Not a string: " + kindOf(input));
        }
        return DataResult.success(input.asText());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the numeric value from a node. This operation succeeds only if
     * the input is a numeric node ({@link IntNode}, {@link LongNode}, {@link FloatNode},
     * {@link DoubleNode}, or {@link ShortNode}).</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is any numeric node type</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a numeric node (e.g., array, object, null, string, boolean)</li>
     * </ul>
     *
     * <p>The returned {@link Number} preserves the original numeric type where possible,
     * allowing callers to use type-specific accessors like {@link Number#intValue()} or
     * {@link Number#doubleValue()}.</p>
     *
     * @param input the node to extract the number from; must not be {@code null}
     * @return a {@link DataResult} containing the number value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Number> getNumberValue(@NotNull final JsonNode input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isNumber()) {
            return DataResult.error("Not a number: " + kindOf(input));
        }
        return DataResult.success(input.numberValue());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the boolean value from a node. This operation succeeds only if
     * the input is a {@link BooleanNode}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link BooleanNode}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link BooleanNode} (e.g., array, object, null, string, number)</li>
     * </ul>
     *
     * <p>Unlike some formats that treat 0/1 or "true"/"false" strings as booleans,
     * this method strictly requires a boolean node type.</p>
     *
     * @param input the node to extract the boolean from; must not be {@code null}
     * @return a {@link DataResult} containing the boolean value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Boolean> getBooleanValue(@NotNull final JsonNode input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isBoolean()) {
            return DataResult.error("Not a boolean: " + kindOf(input));
        }
        return DataResult.success(input.asBoolean());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty array node. This is the canonical way to create an empty
     * list structure in the Jackson TOML format.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>Empty arrays are valid TOML and serialize as {@code []}. The array can be
     * populated with elements of any type.</p>
     *
     * @return a new empty {@link ArrayNode}; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode emptyList() {
        return this.nodeFactory.arrayNode();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new array node containing all elements from the provided stream.
     * Elements are added to the array in encounter order. The stream is consumed
     * completely by this operation.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>The elements can be of different types. Null is an error, because TOML has no null and
     * leaving it out would move the other elements.</p>
     *
     * <p>The result holds the given elements themselves, not copies. This is the way to build a
     * large list without copying it.</p>
     *
     * @param values a stream of nodes to include in the array; must not be {@code null};
     *               may be empty; must not contain {@code null} or {@link NullNode}
     * @return a new {@link ArrayNode} containing all stream elements in order;
     *         never {@code null}
     * @throws IllegalArgumentException if an element is null
     */
    @NotNull
    @Override
    public JsonNode createList(@NotNull final Stream<JsonNode> values) {
        Preconditions.checkNotNull(values, "values must not be null");
        final ArrayNode array = this.nodeFactory.arrayNode();
        values.forEach(value -> {
            if (value == null || value.isNull()) {
                throw new IllegalArgumentException(NULL_IN_LIST);
            }
            array.add(value);
        });
        return array;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the elements of an array node as a stream. This operation succeeds
     * only if the input is an {@link ArrayNode}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is an {@link ArrayNode} (including empty arrays)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not an {@link ArrayNode} (e.g., object, primitive, null)</li>
     * </ul>
     *
     * <p>The returned stream provides sequential access to array elements in order.
     * The stream is lazy and supports short-circuiting operations.</p>
     *
     * @param input the node to extract array elements from; must not be {@code null}
     * @return a {@link DataResult} containing a stream of array elements on success,
     *         or an error message if the input is not an array; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Stream<JsonNode>> getList(@NotNull final JsonNode input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isArray()) {
            return DataResult.error("Not an array: " + kindOf(input));
        }
        return DataResult.success(
                StreamSupport.stream(
                        Spliterators.spliteratorUnknownSize(input.elements(), Spliterator.ORDERED),
                        false
                )
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new array by appending a value to an existing array. This operation
     * creates a new input array to preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input list is an {@link ArrayNode}</li>
     *   <li>Input list is a {@link NullNode} (treated as empty array)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input list is not an array or null (e.g., object, primitive)</li>
     *   <li>The value is null or has a list that contains null</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original list is never modified. The result is a new
     * list that holds the elements of the given one, not copies of them, and a copy of the value. See the class
     * documentation on shared values.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>The value can be of another type than the existing elements. Null is an error, because
     * TOML has no null.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param list  the array to append to; must not be {@code null}; may be
     *              {@link NullNode} (treated as empty array)
     * @param value the value to append; must not be {@code null}
     * @return a {@link DataResult} containing the new array with the appended value,
     *         or an error message if the list is not valid; never {@code null};
     *         a copy beyond the limits is an error result
     */
    @NotNull
    @Override
    public DataResult<JsonNode> mergeToList(@NotNull final JsonNode list,
                                            @NotNull final JsonNode value) {
        Preconditions.checkNotNull(list, "list must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!list.isArray() && !list.isNull()) {
            return DataResult.error("Not an array: " + kindOf(list));
        }
        if (value.isNull()) {
            return DataResult.error(NULL_IN_LIST);
        }
        final ArrayNode result;
        try {
            result = this.nodeFactory.arrayNode();
            if (!list.isNull()) {
                result.addAll((ArrayNode) list);
            }
            result.add(copyWithoutNull(value));
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
        return DataResult.success(result);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty object node. This is the canonical way to create an empty
     * map/table structure in the Jackson TOML format.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>Empty tables are valid TOML. When serialized as the root document, an empty
     * table produces an empty TOML file. As a nested table, it is written as an empty inline
     * table {@code {}}.</p>
     *
     * @return a new empty {@link ObjectNode}; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode emptyMap() {
        return this.nodeFactory.objectNode();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object node from a stream of key-value pairs. Keys must be
     * convertible to strings; entries with {@code null} keys are skipped.</p>
     *
     * <p><b>Key Handling</b></p>
     * <ul>
     *   <li>Keys are converted to strings via {@link JsonNode#asText()}</li>
     *   <li>Entries with {@code null} keys are silently skipped</li>
     *   <li>Duplicate keys result in the last value being retained</li>
     * </ul>
     *
     * <p><b>Value Handling</b></p>
     * <ul>
     *   <li>Entries with {@code null} or {@link NullNode} are left out, because TOML has no null</li>
     *   <li>All other values are added as-is: the result holds the given objects, not copies</li>
     * </ul>
     *
     * <p><b>TOML Context</b></p>
     * <p>TOML table keys can be bare (unquoted) if they contain only alphanumeric
     * characters, underscores, and dashes. Other keys must be quoted. The mapper
     * handles this automatically during serialization.</p>
     *
     * @param entries a stream of key-value pairs; must not be {@code null}; may be empty
     * @return a new {@link ObjectNode} containing all valid entries; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createMap(@NotNull final Stream<Pair<JsonNode, JsonNode>> entries) {
        Preconditions.checkNotNull(entries, "entries must not be null");
        final ObjectNode object = this.nodeFactory.objectNode();
        entries.forEach(pair -> {
            final JsonNode keyNode = pair.first();
            final JsonNode valueNode = pair.second();
            if (keyNode == null) {
                return;
            }
            final String key = keyNode.asText();
            if (valueNode == null || valueNode.isNull()) {
                object.remove(key); // TOML has no null: leave the entry out
            } else {
                object.set(key, valueNode);
            }
        });
        return object;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the entries of an object node as a stream of key-value pairs. This
     * operation succeeds only if the input is an {@link ObjectNode}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is an {@link ObjectNode} (including empty objects)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not an {@link ObjectNode} (e.g., array, primitive, null)</li>
     * </ul>
     *
     * <p>Each entry in the returned stream has:</p>
     * <ul>
     *   <li>Key: a {@link TextNode} containing the field name as a string</li>
     *   <li>Value: the field's {@link JsonNode} value</li>
     * </ul>
     *
     * @param input the node to extract object entries from; must not be {@code null}
     * @return a {@link DataResult} containing a stream of key-value pairs on success,
     *         or an error message if the input is not an object; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Stream<Pair<JsonNode, JsonNode>>> getMapEntries(@NotNull final JsonNode input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isObject()) {
            return DataResult.error("Not an object: " + kindOf(input));
        }
        final Iterator<Map.Entry<String, JsonNode>> fields = input.fields();
        return DataResult.success(
                StreamSupport.stream(
                        Spliterators.spliteratorUnknownSize(fields, Spliterator.ORDERED),
                        false
                ).map(entry -> Pair.of(TextNode.valueOf(entry.getKey()), entry.getValue()))
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object by adding or updating a key-value pair in an existing map.
     * This operation creates a new input map to preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input map is an {@link ObjectNode}</li>
     *   <li>Input map is a {@link NullNode} (treated as empty object)</li>
     *   <li>Key is a {@link TextNode} (textual node)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input map is not an object or null (e.g., array, primitive)</li>
     *   <li>Key is not a textual node</li>
     *   <li>The value has a list that contains null</li>
     * </ul>
     *
     * <p>If the value is null, the result does not have the field, because TOML has no null.</p>
     *
     * <p><strong>Immutability:</strong> The original map is never modified. The result is a new
     * map that holds the values of the given one, not copies of them, and a copy of the value. See the class
     * documentation on shared values.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param map   the object to add the entry to; must not be {@code null}; may be
     *              {@link NullNode} (treated as empty object)
     * @param key   the key for the entry; must not be {@code null}; must be a textual node
     * @param value the value for the entry; must not be {@code null}
     * @return a {@link DataResult} containing the new object with the added entry,
     *         or an error message if parameters are invalid; never {@code null};
     *         a copy beyond the limits is an error result
     */
    @NotNull
    @Override
    public DataResult<JsonNode> mergeToMap(@NotNull final JsonNode map,
                                           @NotNull final JsonNode key,
                                           @NotNull final JsonNode value) {
        Preconditions.checkNotNull(map, "map must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!map.isObject() && !map.isNull()) {
            return DataResult.error("Not an object: " + kindOf(map));
        }
        if (!key.isTextual()) {
            return DataResult.error("Key is not a string: " + kindOf(key));
        }
        final ObjectNode result;
        try {
            result = map.isNull() ? this.nodeFactory.objectNode() : shallowCopy((ObjectNode) map);
            putWithoutNull(result, key.asText(), value);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
        return DataResult.success(result);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object by merging all entries from a second object into a copy
     * of the first object. This operation creates a new outer object or list of the first map to
     * preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Both inputs are {@link ObjectNode} instances</li>
     *   <li>Either input may be a {@link NullNode} (treated as empty object)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>First input is not an object or null</li>
     *   <li>Second input is not an object or null</li>
     *   <li>The second input has a list that contains null</li>
     * </ul>
     *
     * <p><b>Merge Behavior</b></p>
     * <ul>
     *   <li>Entries from the second object override entries with the same key in the first</li>
     *   <li>Entries unique to either object are included in the result</li>
     *   <li>The merge is shallow; nested objects are not recursively merged</li>
     *   <li>A field that is null in the second object is missing in the result</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> Neither input object is modified. The result is a new
     * map that holds the values of the first one, not copies of them, and copies of the values of the second one.
     * See the class documentation on shared values.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param map   the base object; must not be {@code null}; may be {@link NullNode}
     * @param other the object to merge into the base; must not be {@code null}; may be
     *              {@link NullNode}
     * @return a {@link DataResult} containing the merged object, or an error message
     *         if either input is invalid; never {@code null};
     *         a copy beyond the limits is an error result
     */
    @NotNull
    @Override
    public DataResult<JsonNode> mergeToMap(@NotNull final JsonNode map,
                                           @NotNull final JsonNode other) {
        Preconditions.checkNotNull(map, "map must not be null");
        Preconditions.checkNotNull(other, "other must not be null");
        if (!map.isObject() && !map.isNull()) {
            return DataResult.error("First argument is not an object: " + kindOf(map));
        }
        if (!other.isObject() && !other.isNull()) {
            return DataResult.error("Second argument is not an object: " + kindOf(other));
        }
        try {
            final ObjectNode result = map.isNull() ? this.nodeFactory.objectNode() : shallowCopy((ObjectNode) map);
            if (!other.isNull()) {
                other.fields().forEachRemaining(entry -> putWithoutNull(result, entry.getKey(), entry.getValue()));
            }
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Retrieves a field value from an object node by key. Returns {@code null} if
     * the input is not an object or the key does not exist.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>Returns the field value if the input is an {@link ObjectNode} containing the key</li>
     *   <li>Returns {@code null} if the input is not an {@link ObjectNode}</li>
     *   <li>Returns {@code null} if the key does not exist in the object</li>
     * </ul>
     *
     * <p><strong>Note:</strong> This method does not distinguish between a missing key
     * and a key mapped to {@link NullNode}. Use {@link #has(JsonNode, String)} to
     * check for key existence when this distinction matters.</p>
     *
     * <p><b>TOML Context</b></p>
     * <p>Field access uses the exact key string. TOML dotted keys (e.g., {@code a.b.c})
     * are expanded into nested tables during parsing, so use this method to access
     * each level individually.</p>
     *
     * @param input the node to retrieve the field from; must not be {@code null}
     * @param key   the field name to retrieve; must not be {@code null}
     * @return the field value if found, or {@code null} if not found or input is not an object
     */
    @Override
    public @Nullable JsonNode get(@NotNull final JsonNode input,
                                  @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!input.isObject()) {
            return null;
        }
        if (!input.has(key)) {
            return null;
        }
        return input.get(key);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object with a field set to the specified value. This operation
     * creates a new input to preserve immutability.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>If input is an {@link ObjectNode}: creates a new object with its fields and sets the field</li>
     *   <li>If input is not an {@link ObjectNode}: creates a new object with just the field</li>
     *   <li>If the new value is null: the result does not have the field, because TOML has no null</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is an object, the result is a new object that holds the values of its other fields, not copies of them.
     * The new value is copied, so a value that is set in several documents is not shared between them.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param input    the node to set the field on; must not be {@code null}
     * @param key      the field name to set; must not be {@code null}
     * @param newValue the value to set; must not be {@code null}
     * @return a new {@link ObjectNode} with the field set; never {@code null}
     * @throws IllegalArgumentException if the new value has a list that contains null
     * @throws IllegalArgumentException if a copy goes beyond {@link #MAX_DEPTH} or {@link #MAX_REPEATED_VALUES}, or
     *                                  if a list or map contains itself
     */
    @NotNull
    @Override
    public JsonNode set(@NotNull final JsonNode input,
                        @NotNull final String key,
                        @NotNull final JsonNode newValue) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        Preconditions.checkNotNull(newValue, "newValue must not be null");
        if (!input.isObject()) {
            final ObjectNode result = this.nodeFactory.objectNode();
            putWithoutNull(result, key, newValue);
            return result;
        }
        final ObjectNode result = shallowCopy((ObjectNode) input);
        putWithoutNull(result, key, newValue);
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object with a field removed. This operation creates a new object, so that
     * the input stays as it is.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>If input is an {@link ObjectNode}: creates a new object with its fields and removes the field</li>
     *   <li>If input is not an {@link ObjectNode}: returns the input unchanged</li>
     *   <li>If the key does not exist: returns a new object with the same fields</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is an object, the result is a new object that holds the values of its other fields, not copies of
     * them.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param input the node to remove the field from; must not be {@code null}
     * @param key   the field name to remove; must not be {@code null}
     * @return a {@link JsonNode} with the field removed (or unchanged if not applicable);
     *         never {@code null}
     * @throws IllegalArgumentException if a copy goes beyond {@link #MAX_DEPTH} or {@link #MAX_REPEATED_VALUES}, or
     *                                  if a list or map contains itself
     */
    @NotNull
    @Override
    public JsonNode remove(@NotNull final JsonNode input,
                           @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!input.isObject()) {
            return input;
        }
        final ObjectNode result = shallowCopy((ObjectNode) input);
        result.remove(key);
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Checks whether an object node contains a field with the specified key.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>Returns {@code true} if input is an {@link ObjectNode} and contains the key</li>
     *   <li>Returns {@code false} if input is not an {@link ObjectNode}</li>
     *   <li>Returns {@code false} if the key does not exist</li>
     * </ul>
     *
     * <p><strong>Note:</strong> This method returns {@code true} even if the key is
     * mapped to {@link NullNode}. It only checks for key existence, not value validity.</p>
     *
     * @param input the node to check; must not be {@code null}
     * @param key   the field name to check for; must not be {@code null}
     * @return {@code true} if the input is an object containing the key, {@code false} otherwise
     */
    @Override
    public boolean has(@NotNull final JsonNode input,
                       @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!input.isObject()) {
            return false;
        }
        return input.has(key);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Converts data from another {@link DynamicOps} format to Jackson {@link JsonNode}.
     * This method recursively converts all nested structures, handling primitives, lists,
     * and maps appropriately.</p>
     *
     * <p>If the source has the same format, the result is an independent copy in which every value
     * except null stays as it is.</p>
     *
     * <p>A value that is not null never becomes null: if it has no counterpart, the conversion
     * fails.</p>
     *
     * <p><b>Conversion Process</b></p>
     * <p>The conversion attempts to identify the input type in the following order:</p>
     * <ol>
     *   <li><strong>Boolean:</strong> If {@link DynamicOps#getBooleanValue} succeeds,
     *       creates a {@link BooleanNode} with the boolean value</li>
     *   <li><strong>Number:</strong> If {@link DynamicOps#getNumberValue} succeeds,
     *       creates an appropriate numeric node via {@link #createNumeric(Number)}</li>
     *   <li><strong>String:</strong> If {@link DynamicOps#getStringValue} succeeds,
     *       creates a {@link TextNode} with the string value</li>
     *   <li><strong>List:</strong> If {@link DynamicOps#getList} succeeds,
     *       creates an {@link ArrayNode} with recursively converted elements</li>
     *   <li><strong>Map:</strong> If {@link DynamicOps#getMapEntries} succeeds,
     *       creates an {@link ObjectNode} with recursively converted entries</li>
     *   <li><strong>Null:</strong> The null of the source format becomes {@link NullNode#getInstance()}</li>
     *   <li><strong>Anything else:</strong> Throws an {@link IllegalArgumentException} that names
     *       the class of the value</li>
     * </ol>
     *
     * <p><b>Edge Cases</b></p>
     * <ul>
     *   <li>Map entries with {@code null} keys are skipped</li>
     *   <li>Map entries with null values are left out, because TOML has no null</li>
     *   <li>Null in a list is an error</li>
     *   <li>Empty collections are preserved as empty arrays/objects</li>
     * </ul>
     *
     * <p><b>TOML Context</b></p>
     * <p>When converting data intended for TOML serialization, ensure the root element
     * is an object (table).</p>
     *
     * <p><b>Limits</b></p>
     * <p>The conversion follows at most {@link #MAX_DEPTH} levels of lists and maps, without recursion, so it needs no
     * deep stack. A list or map that occurs more than once in the input is converted at each place; a tree built in
     * Java can hold one node in many places, as YAML aliases do, and such repeats make at most
     * {@link #MAX_REPEATED_VALUES} values again. A list or map that contains itself is refused. A text or binary value
     * that occurs more than once is converted once, and repeats at most {@code 10,000,000} characters.</p>
     *
     * @param sourceOps the {@link DynamicOps} instance for the source format; must not be
     *                  {@code null}
     * @param input     the value to convert from the source format; must not be {@code null}
     * @param <U>       the type parameter of the source format
     * @return the converted {@link JsonNode}; never {@code null}; {@link NullNode#getInstance()} if the input
     *         is the null of its format
     * @throws IllegalArgumentException if the input or a value in it has no counterpart in this format, or if lists and
     *                                  maps in it are nested deeper than {@link #MAX_DEPTH}, or if a limit for repeated
     *                                  values is reached,
     *                                  or if a list contains null
     */
    @NotNull
    @Override
    public <U> JsonNode convertTo(@NotNull final DynamicOps<U> sourceOps,
                                  @NotNull final U input) {
        Preconditions.checkNotNull(sourceOps, "sourceOps must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        if (sourceOps instanceof JacksonTomlOps && !Conversions.isNull(sourceOps, input)) {
            return copyWithoutNull((JsonNode) input, 0); // Same format: keep every other value as it is
        }
        return Conversions.convert(sourceOps, input, this);
    }

    /**
     * Copies a value that is put into an array or object, so that it counts as one level deeper, and leaves out every
     * field whose value is null.
     *
     * @param value the value to copy; must not be null in the sense of {@link JsonNode#isNull()}
     * @return a deep copy without null; never {@code null}
     * @throws IllegalArgumentException if a list contains null, or if arrays and objects are nested deeper than
     *                                  {@link #MAX_DEPTH}
     */
    @NotNull
    private JsonNode copyWithoutNull(@NotNull final JsonNode value) {
        return copyWithoutNull(value, 1);
    }

    /**
     * Copies a value that lies below a known number of arrays and objects, and leaves out every field whose value is
     * null.
     *
     * @param value the value to copy; must not be null in the sense of {@link JsonNode#isNull()}
     * @param depth the number of arrays and objects around the value
     * @return a deep copy without null; never {@code null}
     * @throws IllegalArgumentException if a list contains null, or if arrays and objects are nested deeper than
     *                                  {@link #MAX_DEPTH}
     */
    @NotNull
    private JsonNode copyWithoutNull(@NotNull final JsonNode value, final int depth) {
        return TreeCopy.copy(new NodeShape(this.nodeFactory), value, depth);
    }

    /**
     * Copies an object without its values: the result is a new object with the same fields, whose values are the
     * values of the given object. A change of the result leaves the given object as it is, which is all that
     * {@code set}, {@code remove} and the merge methods need, and it costs no walk over the values.
     *
     * @param object the object
     * @return the new object; never {@code null}
     */
    @NotNull
    private ObjectNode shallowCopy(@NotNull final ObjectNode object) {
        final ObjectNode copy = this.nodeFactory.objectNode();
        copy.setAll(object);
        return copy;
    }

    /**
     * The objects and arrays of Jackson, as {@link TreeCopy} needs them.
     *
     * A field with null is left out, and null in an array is refused, as TOML has no null.
     *
     * @param factory the factory for new objects and arrays
     */
    private record NodeShape(@NotNull JsonNodeFactory factory) implements TreeCopy.Shape<JsonNode> {

        @Override
        public boolean isObject(@NotNull final JsonNode node) {
            return node.isObject();
        }

        @Override
        public boolean isArray(@NotNull final JsonNode node) {
            return node.isArray();
        }

        @NotNull
        @Override
        public Iterator<Map.Entry<String, JsonNode>> fields(@NotNull final JsonNode object) {
            return object.fields();
        }

        @NotNull
        @Override
        public Iterator<JsonNode> elements(@NotNull final JsonNode array) {
            return array.elements();
        }

        @NotNull
        @Override
        public JsonNode newObject() {
            return this.factory.objectNode();
        }

        @NotNull
        @Override
        public JsonNode newArray() {
            return this.factory.arrayNode();
        }

        @Override
        public void put(@NotNull final JsonNode object, @NotNull final String key, @NotNull final JsonNode value) {
            if (!value.isNull()) {
                ((ObjectNode) object).set(key, value);
            }
        }

        @Override
        public void add(@NotNull final JsonNode array, @NotNull final JsonNode value) {
            if (value.isNull()) {
                throw new IllegalArgumentException(NULL_IN_LIST);
            }
            ((ArrayNode) array).add(value);
        }

        @NotNull
        @Override
        public JsonNode leaf(@NotNull final JsonNode node) {
            return node.deepCopy();
        }

        @Nullable
        @Override
        public Object scalar(@NotNull final JsonNode node) {
            return JacksonScalars.scalar(node);
        }
    }

    /**
     * Sets a field to a copy of the value, or removes the field if the value is null.
     *
     * @param target the object to change
     * @param key    the name of the field
     * @param value  the value to copy
     * @throws IllegalArgumentException if a list in the value contains null, or if arrays and objects in it are nested
     *                                  deeper than {@link #MAX_DEPTH}
     */
    private void putWithoutNull(@NotNull final ObjectNode target,
                                @NotNull final String key,
                                @NotNull final JsonNode value) {
        putWithoutNull(target, key, value, 1);
    }

    /**
     * Sets a field to a copy of a value that lies below a known number of arrays and objects, or removes the field
     * if the value is null.
     *
     * @param target the object to change
     * @param key    the name of the field
     * @param value  the value to copy
     * @param depth  the number of arrays and objects around the value
     * @throws IllegalArgumentException if a list in the value contains null, or if arrays and objects in it are nested
     *                                  deeper than {@link #MAX_DEPTH}
     */
    private void putWithoutNull(@NotNull final ObjectNode target,
                                @NotNull final String key,
                                @NotNull final JsonNode value,
                                final int depth) {
        if (value.isNull()) {
            target.remove(key);
        } else {
            target.set(key, copyWithoutNull(value, depth));
        }
    }

    /**
     * Names the kind of a value for an error message.
     *
     * <p>Messages name the kind and not the content: text for a large object or array would cost time and memory in
     * proportion to its size for every failed check, and the content can be private.</p>
     *
     * @param value the value
     * @return the {@linkplain JsonNode#getNodeType() node type} in lower case, such as {@code "object"},
     *         {@code "array"}, {@code "string"} or {@code "number"}
     */
    @NotNull
    private static String kindOf(@NotNull final JsonNode value) {
        return value.getNodeType().name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns a string representation of this {@code DynamicOps} instance.
     *
     * <p>This method returns a fixed string identifying the implementation, useful for
     * debugging, logging, and error messages. The string clearly identifies this as the
     * Jackson TOML implementation of {@code DynamicOps}.</p>
     *
     * @return the string {@code "JacksonTomlOps"}; never {@code null}
     */
    @Override
    @NotNull
    public String toString() {
        return "JacksonTomlOps";
    }
}
