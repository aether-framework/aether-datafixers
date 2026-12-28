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

package de.splatgames.aether.datafixers.codec.xml.jackson;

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
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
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
 * A {@link DynamicOps} implementation for Jackson's {@link JsonNode} using XML format via
 * {@link XmlMapper}.
 *
 * <p>This class provides format-agnostic data manipulation capabilities for Jackson's XML
 * tree model, enabling the Aether Datafixers system to read, write, and transform XML data
 * without coupling application code to Jackson-specific APIs. It serves as the bridge between
 * the abstract data fixer operations and Jackson's XML-backed node model.</p>
 *
 * <h2>Design Pattern</h2>
 * <p>This class implements a hybrid Singleton/Factory pattern:</p>
 * <ul>
 *   <li>Use {@link #INSTANCE} for default XML configuration (recommended for most use cases)</li>
 *   <li>Use the {@link #JacksonXmlOps(XmlMapper)} constructor for custom XML configurations</li>
 * </ul>
 * <p>The singleton instance is appropriate when:</p>
 * <ul>
 *   <li>Default XML serialization settings are acceptable</li>
 *   <li>No special namespace handling is required</li>
 *   <li>Standard XML element naming conventions are used</li>
 * </ul>
 * <p>Custom instances are appropriate when:</p>
 * <ul>
 *   <li>Custom serialization features are needed (e.g., an XML declaration)</li>
 *   <li>XML namespace configuration is required</li>
 *   <li>Specific XML formatting options are needed</li>
 * </ul>
 *
 * <h2>Text Next to Attributes or Child Elements</h2>
 * <p>{@link XmlMapper} reads an attribute as a field like a child element. If an element holds text
 * as well, as in {@code <name lang="de">Al</name>}, the text gets the empty field name:
 * {@code {"lang":"de","":"Al"}}. Such a tree cannot be written as XML again, because the empty name
 * is no element name, and {@link XmlMapper} does not report this. Rename or remove the field with the
 * empty name before you write the data.</p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Basic Encoding/Decoding</h3>
 * <pre>{@code
 * // Encode a value to XML using a codec
 * DataResult<JsonNode> encoded = playerCodec.encodeStart(JacksonXmlOps.INSTANCE, player);
 *
 * // Decode XML to a typed value
 * DataResult<Player> decoded = playerCodec.parse(JacksonXmlOps.INSTANCE, xmlNode);
 *
 * // Serialize to XML string
 * String xmlString = JacksonXmlOps.INSTANCE.mapper().writeValueAsString(encoded.result().get());
 * }</pre>
 *
 * <h3>Creating Dynamic Wrappers</h3>
 * <pre>{@code
 * // Parse XML string to JsonNode
 * JsonNode xmlNode = JacksonXmlOps.INSTANCE.mapper().readTree(xmlString);
 *
 * // Wrap existing XML data for manipulation
 * Dynamic<JsonNode> dynamic = new Dynamic<>(JacksonXmlOps.INSTANCE, xmlNode);
 *
 * // Access nested elements. getOrEmpty is safe if one is missing: get returns null then
 * Optional<String> name = dynamic.getOrEmpty("player").getOrEmpty("name").asString().result();
 *
 * // Transform data
 * Dynamic<JsonNode> updated = dynamic.set("version", dynamic.createInt(2));
 * }</pre>
 *
 * <h3>Custom XmlMapper Configuration</h3>
 * <pre>{@code
 * // Create custom XmlMapper with specific settings
 * XmlMapper customMapper = XmlMapper.builder()
 *     .configure(ToXmlGenerator.Feature.WRITE_XML_DECLARATION, true)
 *     .build();
 *
 * // Create ops instance with custom mapper
 * JacksonXmlOps customOps = new JacksonXmlOps(customMapper);
 *
 * // Use for XML-specific operations
 * DataResult<JsonNode> result = myCodec.encodeStart(customOps, value);
 * }</pre>
 *
 * <h3>Format Conversion</h3>
 * <pre>{@code
 * // Convert from Gson JSON to Jackson XML
 * JsonNode xmlNode = JacksonXmlOps.INSTANCE.convertTo(GsonOps.INSTANCE, gsonElement);
 *
 * // Convert from Jackson JSON to Jackson XML
 * JsonNode xmlFromJson = JacksonXmlOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, jsonNode);
 * }</pre>
 *
 * <h2>XML-Specific Considerations</h2>
 * <p>XML has fundamental structural differences compared to JSON that affect how data is
 * represented and manipulated:</p>
 *
 * <h3>Root Element Requirement</h3>
 * <p>XML documents must have exactly one root element. When serializing to XML string format,
 * ensure your data structure has a single root or wrap it appropriately:</p>
 * <pre>{@code
 * // Valid: Single root element
 * <root>
 *   <name>value</name>
 *   <count>42</count>
 * </root>
 *
 * // Invalid: Multiple root elements
 * <name>value</name>
 * <count>42</count>
 * }</pre>
 *
 * <h3>Attributes vs Elements</h3>
 * <p>XML distinguishes between attributes and child elements. Jackson's {@link XmlMapper}
 * configuration determines how object properties are serialized. By default, properties
 * become child elements, but this can be customized with Jackson annotations or mapper
 * configuration.</p>
 *
 * <p><b>Important:</b> The {@code DynamicOps<JsonNode>} model treats all properties uniformly
 * as map entries. XML attribute information is <b>not preserved</b> through Dynamic round-trips.
 * Attributes become nested map entries indistinguishable from child elements, and re-serialized
 * XML may differ structurally from the original. For use cases requiring attribute fidelity,
 * process XML directly with Jackson's XML annotations rather than through the Dynamic API.</p>
 *
 * <h3>Arrays and Repeated Elements</h3>
 * <p>XML has no native array type. A list in a tree is written as repeated elements with the name of
 * its field, without an element around them:</p>
 * <pre>{@code
 * <item>value1</item>
 * <item>value2</item>
 * }</pre>
 * <p>The {@code defaultUseWrapper} setting of {@link XmlMapper} changes nothing about that: it applies to
 * Java classes and not to trees. After reading, repeated elements are a list again, but a single element
 * is a single value.</p>
 *
 * <h3>Mixed Content</h3>
 * <p>XML allows mixed content (text and elements interleaved), which has no direct JSON
 * equivalent. Jackson handles this through special property naming conventions, but
 * complex mixed content scenarios may require custom handling.</p>
 *
 * <h2>Type Mapping</h2>
 * <p>The following table shows how Java/abstract types map to Jackson XML node types:</p>
 * <table class="striped">
 *   <caption>Type Mapping between Java and Jackson XML Nodes</caption>
 *   <tr><th>Java Type</th><th>Jackson Node Type</th><th>XML Representation</th></tr>
 *   <tr><td>{@code boolean}</td><td>{@link BooleanNode}</td><td>{@code <field>true</field>}</td></tr>
 *   <tr><td>{@code int}</td><td>{@link IntNode}</td><td>{@code <field>42</field>}</td></tr>
 *   <tr><td>{@code long}</td><td>{@link LongNode}</td><td>{@code <field>9223372036854775807</field>}</td></tr>
 *   <tr><td>{@code float}</td><td>{@link FloatNode}</td><td>{@code <field>3.14</field>}</td></tr>
 *   <tr><td>{@code double}</td><td>{@link DoubleNode}</td><td>{@code <field>3.141592653589793</field>}</td></tr>
 *   <tr><td>{@code byte, short}</td><td>{@link ShortNode}</td><td>{@code <field>127</field>}</td></tr>
 *   <tr><td>{@code String}</td><td>{@link TextNode}</td><td>{@code <field>text</field>}</td></tr>
 *   <tr><td>{@code List/Stream}</td><td>{@link ArrayNode}</td><td>Repeated elements</td></tr>
 *   <tr><td>{@code Map/Object}</td><td>{@link ObjectNode}</td><td>Element with child elements</td></tr>
 *   <tr><td>{@code null/empty}</td><td>{@link NullNode}</td><td>Empty element or omitted</td></tr>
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
 *   <li>Type mismatches result in {@link DataResult#error(String)} with descriptive messages</li>
 *   <li>Successful operations return {@link DataResult#success(Object)}</li>
 *   <li>Callers should check {@link DataResult#isSuccess()} or use {@link DataResult#result()}</li>
 * </ul>
 * <p>Error messages name the kind of the value and not its content, which can be large or private.
 * For example: {@code "Not an array: object"}</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Thread safety depends on the {@link XmlMapper} configuration:</p>
 * <ul>
 *   <li>The {@link #INSTANCE} singleton is thread-safe for read operations</li>
 *   <li>Custom instances are thread-safe if their {@link XmlMapper} is not modified after
 *       construction</li>
 *   <li>All data manipulation operations are stateless and side-effect free</li>
 *   <li>The underlying {@link JsonNodeFactory} is thread-safe</li>
 * </ul>
 * <p><strong>Important:</strong> {@link XmlMapper} instances are thread-safe for parsing and
 * serialization after configuration is complete. Do not modify the mapper configuration after
 * passing it to this constructor.</p>
 *
 * <h2>Performance Considerations</h2>
 * <ul>
 *   <li>{@code set}, {@code remove} and the merge methods take time in the number of fields or elements of the outer
 *       object or array, plus the size of the value they put in; {@code convertTo} with this adapter copies every
 *       level</li>
 *   <li>Prefer batch modifications via {@link #createMap(Stream)} over repeated {@link #set}
 *       calls to minimize copying overhead</li>
 *   <li>Stream-based operations are lazy and support short-circuiting</li>
 *   <li>The {@link JsonNodeFactory} is cached per instance to avoid repeated lookups</li>
 *   <li>For high-throughput XML processing, consider reusing a single {@code JacksonXmlOps}
 *       instance rather than creating new ones</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see DynamicOps
 * @see de.splatgames.aether.datafixers.api.dynamic.Dynamic
 * @see JsonNode
 * @see XmlMapper
 * @see DataResult
 * @since 0.4.0
 */
public final class JacksonXmlOps implements DynamicOps<JsonNode> {

    /**
     * The deepest nesting of lists and maps that {@link #convertTo(DynamicOps, Object)} follows: {@value}. A deeper
     * value is an {@link IllegalArgumentException} and not a {@link StackOverflowError}.
     *
     * @since 1.0.0
     */
    public static final int MAX_DEPTH = Conversions.MAX_DEPTH;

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
     * The singleton instance of {@code JacksonXmlOps} with a default {@link XmlMapper}.
     *
     * <p>This instance should be used for most XML operations throughout the application.
     * It uses a standard {@link XmlMapper} with default settings, which is suitable for
     * typical XML processing scenarios.</p>
     *
     * <p><b>Default Configuration</b></p>
     * <p>The default {@link XmlMapper} uses:</p>
     * <ul>
     *   <li>Standard XML element naming (property names become element names)</li>
     *   <li>Repeated elements for the lists of a tree, without a wrapper element</li>
     *   <li>No XML declaration by default</li>
     *   <li>UTF-8 encoding</li>
     * </ul>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Direct usage
     * JsonNode xml = JacksonXmlOps.INSTANCE.createString("hello");
     *
     * // With Dynamic
     * Dynamic<JsonNode> dynamic = new Dynamic<>(JacksonXmlOps.INSTANCE, xmlNode);
     *
     * // With Codecs
     * DataResult<JsonNode> result = myCodec.encodeStart(JacksonXmlOps.INSTANCE, value);
     *
     * // Access the underlying mapper for serialization
     * String xmlString = JacksonXmlOps.INSTANCE.mapper().writeValueAsString(node);
     * }</pre>
     *
     * <p>For custom XML configuration (namespaces, formatting, etc.), create a new instance
     * using {@link #JacksonXmlOps(XmlMapper)} with a configured {@link XmlMapper}.</p>
     */
    public static final JacksonXmlOps INSTANCE = new JacksonXmlOps(new XmlMapper());

    /**
     * The XML mapper used for node creation and XML-specific operations.
     *
     * <p>This mapper provides the {@link JsonNodeFactory} used for creating all node instances
     * and can be accessed via {@link #mapper()} for additional XML operations such as
     * serialization to/from XML strings.</p>
     *
     * <p>The mapper should not be modified after construction to ensure thread safety.</p>
     */
    private final XmlMapper mapper;

    /**
     * The node factory used for creating all JSON node instances.
     *
     * <p>This factory is obtained from the {@link XmlMapper} at construction time and cached
     * to avoid repeated lookups. It is used by all node creation methods to ensure consistency
     * with the mapper's configuration.</p>
     */
    private final JsonNodeFactory nodeFactory;

    /**
     * Creates a new {@code JacksonXmlOps} instance with the specified {@link XmlMapper}.
     *
     * <p>Use this constructor when you need custom XML configuration, such as:</p>
     * <ul>
     *   <li>Custom namespace handling</li>
     *   <li>Specific XML formatting options</li>
     *   <li>Modified array wrapping behavior</li>
     *   <li>Custom serialization features</li>
     * </ul>
     *
     * <p><b>Example</b></p>
     * <pre>{@code
     * XmlMapper customMapper = XmlMapper.builder()
     *     .configure(ToXmlGenerator.Feature.WRITE_XML_DECLARATION, true)
     *     .configure(SerializationFeature.INDENT_OUTPUT, true)
     *     .build();
     *
     * JacksonXmlOps customOps = new JacksonXmlOps(customMapper);
     * }</pre>
     *
     * <p><strong>Thread Safety:</strong> The provided mapper should not be modified after
     * being passed to this constructor. {@link XmlMapper} instances are thread-safe for
     * read operations after configuration is complete.</p>
     *
     * @param mapper the XML mapper to use for node creation and XML operations;
     *               must not be {@code null}
     * @throws NullPointerException if {@code mapper} is {@code null} (implicit via field access)
     */
    @SuppressFBWarnings(
            value = "EI_EXPOSE_REP2",
            justification = "XmlMapper is intentionally stored by reference to provide direct mapper access via mapper() method."
    )
    public JacksonXmlOps(@NotNull final XmlMapper mapper) {
        Preconditions.checkNotNull(mapper, "mapper must not be null");
        this.mapper = mapper;
        this.nodeFactory = mapper.getNodeFactory();
    }

    /**
     * Returns the {@link XmlMapper} used by this instance.
     *
     * <p>This method provides access to the underlying mapper for operations outside the
     * {@link DynamicOps} interface, such as:</p>
     * <ul>
     *   <li>Serializing nodes to XML strings: {@code mapper().writeValueAsString(node)}</li>
     *   <li>Parsing XML strings to nodes: {@code mapper().readTree(xmlString)}</li>
     *   <li>Configuring XML-specific serialization features</li>
     *   <li>Working with XML namespaces</li>
     * </ul>
     *
     * <p><b>Example</b></p>
     * <pre>{@code
     * // Serialize to XML string
     * String xml = JacksonXmlOps.INSTANCE.mapper().writeValueAsString(node);
     *
     * // Parse XML string
     * JsonNode parsed = JacksonXmlOps.INSTANCE.mapper().readTree(xmlString);
     *
     * // Pretty print
     * String prettyXml = JacksonXmlOps.INSTANCE.mapper()
     *     .writerWithDefaultPrettyPrinter()
     *     .writeValueAsString(node);
     * }</pre>
     *
     * <p><strong>Warning:</strong> Do not modify the returned mapper's configuration if the
     * instance is shared across threads. Configuration changes after construction may cause
     * thread safety issues.</p>
     *
     * @return the XML mapper used by this instance; never {@code null}
     */
    @NotNull
    @SuppressFBWarnings(
            value = "EI_EXPOSE_REP",
            justification = "XmlMapper exposure is intentional API design for serialization and parsing operations."
    )
    public XmlMapper mapper() {
        return this.mapper;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the JSON/XML null value, which represents the absence of a value. This is
     * the canonical "empty" value for the Jackson XML format and is used when:</p>
     * <ul>
     *   <li>A field has no value</li>
     *   <li>A conversion cannot determine the appropriate type</li>
     *   <li>An optional value is absent</li>
     * </ul>
     *
     * <p><strong>XML Representation:</strong> In XML output, null values may be represented
     * as empty elements, omitted entirely, or with {@code xsi:nil="true"} depending on the
     * {@link XmlMapper} configuration and serialization context.</p>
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
     * <p>Determines whether the given node represents a map/object structure. In Jackson
     * terminology, this corresponds to an {@link ObjectNode} which contains key-value pairs
     * where keys are always strings. In XML, this represents an element with child elements.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>In XML, object nodes correspond to elements containing child elements:</p>
     * <pre>{@code
     * <parent>
     *   <child1>value1</child1>
     *   <child2>value2</child2>
     * </parent>
     * }</pre>
     *
     * @param value the JSON node to check; must not be {@code null}
     * @return {@code true} if the value is an {@link ObjectNode}, {@code false} otherwise
     *         (including for {@link NullNode}, {@link ArrayNode}, and primitive nodes)
     */
    @Override
    public boolean isMap(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isObject();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a list/array structure. In Jackson
     * terminology, this corresponds to an {@link ArrayNode} which contains an ordered
     * sequence of elements.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>XML has no native array type. Arrays are represented as repeated elements or wrapped
     * in container elements. When parsed, Jackson's {@link XmlMapper} converts these to
     * {@link ArrayNode} instances:</p>
     * <pre>{@code
     * <!-- Wrapped array (typical representation) -->
     * <items>
     *   <item>value1</item>
     *   <item>value2</item>
     * </items>
     * }</pre>
     *
     * @param value the JSON node to check; must not be {@code null}
     * @return {@code true} if the value is an {@link ArrayNode}, {@code false} otherwise
     *         (including for {@link NullNode}, {@link ObjectNode}, and primitive nodes)
     */
    @Override
    public boolean isList(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isArray();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a string value. In Jackson
     * terminology, this corresponds to a {@link TextNode}.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>In XML, string values are typically represented as text content within elements:</p>
     * <pre>{@code
     * <name>John Doe</name>
     * }</pre>
     *
     * <p>A binary value counts as a string, because it can be read as Base64 text.</p>
     *
     * @param value the JSON node to check; must not be {@code null}
     * @return {@code true} if the value is a {@link TextNode}, {@code false} otherwise
     *         (including for numeric and boolean nodes)
     */
    @Override
    public boolean isString(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isTextual() || value.isBinary();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a numeric value. This includes all
     * numeric node types: {@link IntNode}, {@link LongNode}, {@link FloatNode},
     * {@link DoubleNode}, and {@link ShortNode}.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>XML has no native numeric types; numbers are represented as text. Jackson parses
     * numeric text content into appropriate node types based on the value:</p>
     * <pre>{@code
     * <count>42</count>      <!-- Parsed as IntNode -->
     * <price>19.99</price>   <!-- Parsed as DoubleNode -->
     * }</pre>
     *
     * @param value the JSON node to check; must not be {@code null}
     * @return {@code true} if the value is a numeric node, {@code false} otherwise
     *         (including for string and boolean nodes)
     */
    @Override
    public boolean isNumber(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isNumber();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given node represents a boolean value. In Jackson
     * terminology, this corresponds to a {@link BooleanNode}.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>XML has no native boolean type. Boolean values are typically represented as
     * the text "true" or "false":</p>
     * <pre>{@code
     * <enabled>true</enabled>
     * <active>false</active>
     * }</pre>
     *
     * @param value the JSON node to check; must not be {@code null}
     * @return {@code true} if the value is a {@link BooleanNode}, {@code false} otherwise
     *         (including for string and numeric nodes)
     */
    @Override
    public boolean isBoolean(@NotNull final JsonNode value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isBoolean();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new text node from the given string value. The resulting {@link TextNode}
     * will return {@code true} for {@link JsonNode#isTextual()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, text nodes become element text content:</p>
     * <pre>{@code
     * <element>string value here</element>
     * }</pre>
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
     * <p>Creates a new integer node from the given value. The resulting {@link IntNode}
     * will return {@code true} for {@link JsonNode#isNumber()} and {@link JsonNode#isInt()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, integer nodes become numeric text content:</p>
     * <pre>{@code
     * <count>42</count>
     * }</pre>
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
     * <p>Creates a new long node from the given value. The resulting {@link LongNode}
     * will return {@code true} for {@link JsonNode#isNumber()} and {@link JsonNode#isLong()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, long nodes become numeric text content:</p>
     * <pre>{@code
     * <timestamp>1609459200000</timestamp>
     * }</pre>
     *
     * <p><strong>Note:</strong> XML has no native distinction between integer and long types.
     * Very large long values may lose precision when processed by other systems that parse
     * XML numeric content as standard integers or floating-point numbers.</p>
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
     * <p>Creates a new float node from the given value. The resulting {@link FloatNode}
     * will return {@code true} for {@link JsonNode#isNumber()} and {@link JsonNode#isFloat()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, float nodes become numeric text content:</p>
     * <pre>{@code
     * <price>19.99</price>
     * }</pre>
     *
     * <p><strong>Note:</strong> Special float values ({@link Float#NaN},
     * {@link Float#POSITIVE_INFINITY}, {@link Float#NEGATIVE_INFINITY}) may not be valid
     * XML numeric content and could cause issues during serialization or when processed
     * by other XML parsers.</p>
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
     * <p>Creates a new double node from the given value. The resulting {@link DoubleNode}
     * will return {@code true} for {@link JsonNode#isNumber()} and {@link JsonNode#isDouble()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, double nodes become numeric text content:</p>
     * <pre>{@code
     * <latitude>52.520008</latitude>
     * }</pre>
     *
     * <p><strong>Note:</strong> Special double values ({@link Double#NaN},
     * {@link Double#POSITIVE_INFINITY}, {@link Double#NEGATIVE_INFINITY}) may not be valid
     * XML numeric content and could cause issues during serialization or when processed
     * by other XML parsers.</p>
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
     * <p>Creates a new numeric node from the given byte value. The value is stored as a
     * {@link ShortNode} because Jackson does not have a dedicated byte node type.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, byte values become numeric text content:</p>
     * <pre>{@code
     * <flags>127</flags>
     * }</pre>
     *
     * <p><strong>Note:</strong> XML does not have a dedicated byte type. The value is
     * stored as a short integer, and type information may be lost during round-trips
     * through XML serialization.</p>
     *
     * @param value the byte value to wrap
     * @return a new {@link ShortNode} containing the byte value as a short; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createByte(final byte value) {
        return ShortNode.valueOf(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new short node from the given value. The resulting {@link ShortNode}
     * will return {@code true} for {@link JsonNode#isNumber()} and {@link JsonNode#isShort()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, short nodes become numeric text content:</p>
     * <pre>{@code
     * <port>8080</port>
     * }</pre>
     *
     * <p><strong>Note:</strong> XML does not have a dedicated short type. The value is
     * stored as a number, and specific type information may be lost during round-trips
     * through XML serialization.</p>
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
     * <p>Creates a new boolean node from the given value. The resulting {@link BooleanNode}
     * will return {@code true} for {@link JsonNode#isBoolean()}.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, boolean nodes become text content "true" or "false":</p>
     * <pre>{@code
     * <enabled>true</enabled>
     * <visible>false</visible>
     * }</pre>
     *
     * @param value the boolean value to wrap
     * @return a {@link BooleanNode} for the given value (uses cached instances);
     *         never {@code null}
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
     * inspects the runtime type of the number and creates the most appropriate node type:</p>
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
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, all numeric types become numeric text content:</p>
     * <pre>{@code
     * <value>42</value>
     * <ratio>0.75</ratio>
     * }</pre>
     *
     * @param value the number value to wrap; must not be {@code null}
     * @return a new numeric node appropriate for the number's type; never {@code null}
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
     * <p>Extracts the string value from a JSON node. This operation succeeds only if
     * the input is a {@link TextNode}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link TextNode}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link TextNode} (e.g., array, object, null, numeric, boolean)</li>
     * </ul>
     *
     * <p><b>XML Context</b></p>
     * <p>This method extracts text content from XML elements that were parsed as text nodes:</p>
     * <pre>{@code
     * <name>John Doe</name>  <!-- getStringValue returns "John Doe" -->
     * }</pre>
     *
     * <p>A {@link com.fasterxml.jackson.databind.node.BinaryNode} is read as Base64 text.</p>
     *
     * @param input the JSON node to extract the string from; must not be {@code null}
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
     * <p>Extracts the numeric value from a JSON node. This operation succeeds only if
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
     *   <li>Input is not a numeric node (e.g., array, object, null, text, boolean)</li>
     * </ul>
     *
     * <p>The returned {@link Number} preserves the original numeric type where possible,
     * allowing callers to use type-specific accessors like {@link Number#intValue()} or
     * {@link Number#doubleValue()}.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>This method extracts numeric content from XML elements that were parsed as numbers:</p>
     * <pre>{@code
     * <count>42</count>  <!-- getNumberValue returns Integer(42) -->
     * <price>19.99</price>  <!-- getNumberValue returns Double(19.99) -->
     * }</pre>
     *
     * @param input the JSON node to extract the number from; must not be {@code null}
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
     * <p>Extracts the boolean value from a JSON node. This operation succeeds only if
     * the input is a {@link BooleanNode}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link BooleanNode}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link BooleanNode} (e.g., array, object, null, text, numeric)</li>
     * </ul>
     *
     * <p><b>XML Context</b></p>
     * <p>This method extracts boolean content from XML elements that were parsed as booleans:</p>
     * <pre>{@code
     * <enabled>true</enabled>  <!-- getBooleanValue returns true -->
     * <active>false</active>  <!-- getBooleanValue returns false -->
     * }</pre>
     *
     * @param input the JSON node to extract the boolean from; must not be {@code null}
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
     * list structure in the Jackson XML format.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, empty arrays may be represented as empty wrapper elements
     * or omitted entirely depending on the {@link XmlMapper} configuration:</p>
     * <pre>{@code
     * <items></items>  <!-- or simply omitted -->
     * }</pre>
     *
     * @return a new empty {@link ArrayNode} created via the cached {@link JsonNodeFactory};
     *         never {@code null}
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
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, arrays become repeated elements or wrapped arrays:</p>
     * <pre>{@code
     * <items>
     *   <item>value1</item>
     *   <item>value2</item>
     *   <item>value3</item>
     * </items>
     * }</pre>
     *
     * <p><strong>Note:</strong> {@code null} elements in the stream will be added as-is,
     * which may cause issues. Ensure the stream contains only valid {@link JsonNode}
     * instances.</p>
     *
     * <p>The result holds the given elements themselves, not copies. This is the way to build a
     * large list without copying it.</p>
     *
     * @param values a stream of JSON nodes to include in the array; must not be {@code null};
     *               may be empty
     * @return a new {@link ArrayNode} containing all stream elements in order; never {@code null}
     */
    @NotNull
    @Override
    public JsonNode createList(@NotNull final Stream<JsonNode> values) {
        Preconditions.checkNotNull(values, "values must not be null");
        final ArrayNode array = this.nodeFactory.arrayNode();
        values.forEach(array::add);
        return array;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the elements of an array node as a stream. This operation succeeds only
     * if the input is an {@link ArrayNode}.</p>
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
     * The stream does not support parallel processing.</p>
     *
     * @param input the JSON node to extract array elements from; must not be {@code null}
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
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original list is never modified. The result is a new
     * list that holds the elements of the given one, not copies of them, and a copy of the value. See the class
     * documentation on shared values.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>When the result is serialized to XML, the appended element becomes an additional
     * repeated element:</p>
     * <pre>{@code
     * <!-- Before: <items><item>a</item><item>b</item></items> -->
     * <!-- After:  <items><item>a</item><item>b</item><item>c</item></items> -->
     * }</pre>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param list  the array to append to; must not be {@code null}; may be a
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
        try {
            final ArrayNode result = this.nodeFactory.arrayNode();
            if (!list.isNull()) {
                result.addAll((ArrayNode) list);
            }
            result.add(copy(value, 1));
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty object node. This is the canonical way to create an empty
     * map structure in the Jackson XML format.</p>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, empty objects become empty elements:</p>
     * <pre>{@code
     * <element></element>  <!-- or <element/> -->
     * }</pre>
     *
     * @return a new empty {@link ObjectNode} created via the cached {@link JsonNodeFactory};
     *         never {@code null}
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
     * JSON nodes that can be converted to strings; entries with {@code null} keys are skipped.</p>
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
     *   <li>{@code null} values are converted to {@link NullNode}</li>
     *   <li>All other values are added as-is: the result holds the given objects, not copies</li>
     * </ul>
     *
     * <p><b>XML Representation</b></p>
     * <p>When serialized to XML, object entries become child elements:</p>
     * <pre>{@code
     * <parent>
     *   <name>John</name>
     *   <age>30</age>
     * </parent>
     * }</pre>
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
            object.set(key, valueNode != null ? valueNode : NullNode.getInstance());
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
     * <p><b>XML Context</b></p>
     * <p>For XML data, object entries correspond to child elements:</p>
     * <pre>{@code
     * <parent>
     *   <name>John</name>  <!-- Entry: ("name", TextNode("John")) -->
     *   <age>30</age>      <!-- Entry: ("age", IntNode(30)) -->
     * </parent>
     * }</pre>
     *
     * @param input the JSON node to extract object entries from; must not be {@code null}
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
     *   <li>Key is a text node (string)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input map is not an object or null (e.g., array, primitive)</li>
     *   <li>Key is not a text node</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original map is never modified. The result is a new
     * map that holds the values of the given one, not copies of them, and a copy of the value. See the class
     * documentation on shared values.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>The added entry becomes a child element in XML:</p>
     * <pre>{@code
     * <!-- Before: <parent><name>John</name></parent> -->
     * <!-- After:  <parent><name>John</name><age>30</age></parent> -->
     * }</pre>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param map   the object to add the entry to; must not be {@code null}; may be a
     *              {@link NullNode} (treated as empty object)
     * @param key   the key for the entry; must not be {@code null}; must be a text node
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
        try {
            final ObjectNode result = map.isNull() ? this.nodeFactory.objectNode() : shallowCopy((ObjectNode) map);
            result.set(key.asText(), copy(value, 1));
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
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
     * </ul>
     *
     * <p><b>Merge Behavior</b></p>
     * <ul>
     *   <li>Entries from the second object override entries with the same key in the first</li>
     *   <li>Entries unique to either object are included in the result</li>
     *   <li>Order is based on {@link ObjectNode} implementation (typically insertion order)</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> Neither input object is modified. The result is a new
     * map that holds the values of the first one, not copies of them, and copies of the values of the second one.
     * See the class documentation on shared values.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>Merged entries become combined child elements:</p>
     * <pre>{@code
     * <!-- Map 1: <obj><a>1</a><b>2</b></obj> -->
     * <!-- Map 2: <obj><b>3</b><c>4</c></obj> -->
     * <!-- Result: <obj><a>1</a><b>3</b><c>4</c></obj> -->
     * }</pre>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param map   the base object; must not be {@code null}; may be a {@link NullNode}
     * @param other the object to merge into the base; must not be {@code null}; may be a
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
                final Iterator<Map.Entry<String, JsonNode>> fields = other.fields();
                while (fields.hasNext()) {
                    final Map.Entry<String, JsonNode> entry = fields.next();
                    result.set(entry.getKey(), copy(entry.getValue(), 1));
                }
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
     * and a key mapped to {@link NullNode}. Use {@link #has(JsonNode, String)} to check
     * for key existence when this distinction matters.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>For XML data, this retrieves child elements by name:</p>
     * <pre>{@code
     * <parent>
     *   <name>John</name>  <!-- get(parent, "name") returns TextNode("John") -->
     * </parent>
     * }</pre>
     *
     * @param input the JSON node to retrieve the field from; must not be {@code null}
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
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is an object, the result is a new object that holds the values of its other fields, not copies of them.
     * The new value is copied, so a value that is set in several documents is not shared between them.</p>
     *
     * <p><b>XML Context</b></p>
     * <p>The set field becomes a child element:</p>
     * <pre>{@code
     * <!-- Input: <parent><a>1</a></parent> -->
     * <!-- set(input, "b", IntNode(2)) -->
     * <!-- Result: <parent><a>1</a><b>2</b></parent> -->
     * }</pre>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param input    the JSON node to set the field on; must not be {@code null}
     * @param key      the field name to set; must not be {@code null}
     * @param newValue the value to set; must not be {@code null}
     * @return a new {@link ObjectNode} with the field set; never {@code null}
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
            result.set(key, copy(newValue, 1));
            return result;
        }
        final ObjectNode result = shallowCopy((ObjectNode) input);
        result.set(key, copy(newValue, 1));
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
     * <p><b>XML Context</b></p>
     * <p>The removed field is omitted from the result:</p>
     * <pre>{@code
     * <!-- Input: <parent><a>1</a><b>2</b></parent> -->
     * <!-- remove(input, "b") -->
     * <!-- Result: <parent><a>1</a></parent> -->
     * }</pre>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param input the JSON node to remove the field from; must not be {@code null}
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
     * <p><b>XML Context</b></p>
     * <p>For XML data, this checks for the existence of child elements:</p>
     * <pre>{@code
     * <parent>
     *   <name>John</name>
     * </parent>
     * <!-- has(parent, "name") returns true -->
     * <!-- has(parent, "age") returns false -->
     * }</pre>
     *
     * @param input the JSON node to check; must not be {@code null}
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
     * <p>Converts data from another {@link DynamicOps} format to Jackson {@link JsonNode}
     * for XML processing. This method recursively converts all nested structures, handling
     * primitives, lists, and maps appropriately.</p>
     *
     * <p>If the source has the same format, the result is an independent copy in which every value
     * stays as it is.</p>
     *
     * <p>A value that is not null never becomes null: if it has no counterpart, the conversion
     * fails.</p>
     *
     * <p><b>Conversion Process</b></p>
     * <p>The conversion attempts to identify the input type in the following order:</p>
     * <ol>
     *   <li><strong>Boolean:</strong> If {@link DynamicOps#getBooleanValue} succeeds,
     *       creates a {@link BooleanNode}</li>
     *   <li><strong>Number:</strong> If {@link DynamicOps#getNumberValue} succeeds,
     *       creates an appropriate numeric node via {@link #createNumeric(Number)}</li>
     *   <li><strong>String:</strong> If {@link DynamicOps#getStringValue} succeeds,
     *       creates a {@link TextNode}</li>
     *   <li><strong>List:</strong> If {@link DynamicOps#getList} succeeds,
     *       creates an {@link ArrayNode} with recursively converted elements</li>
     *   <li><strong>Map:</strong> If {@link DynamicOps#getMapEntries} succeeds,
     *       creates an {@link ObjectNode} with recursively converted entries</li>
     *   <li><strong>Null:</strong> The null of the source format becomes {@link NullNode}</li>
     *   <li><strong>Anything else:</strong> Throws an {@link IllegalArgumentException} that names
     *       the class of the value</li>
     * </ol>
     *
     * <p><b>Edge Cases</b></p>
     * <ul>
     *   <li>Map entries with {@code null} keys are skipped</li>
     *   <li>Map entries with {@code null} values are converted to {@link NullNode}</li>
     *   <li>Empty collections are preserved as empty arrays/objects</li>
     * </ul>
     *
     * <p><b>XML Considerations</b></p>
     * <p>When converting to XML format, be aware that:</p>
     * <ul>
     *   <li>The converted data should have a single root element for valid XML serialization</li>
     *   <li>Array elements will be serialized according to the {@link XmlMapper} configuration</li>
     *   <li>Map keys become element names, which must be valid XML element names</li>
     * </ul>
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
     *                                  values is reached
     */
    @NotNull
    @Override
    public <U> JsonNode convertTo(@NotNull final DynamicOps<U> sourceOps,
                                  @NotNull final U input) {
        Preconditions.checkNotNull(sourceOps, "sourceOps must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        if (sourceOps instanceof JacksonXmlOps && !Conversions.isNull(sourceOps, input)) {
            return copy((JsonNode) input, 0); // Same format: keep every value as it is
        }
        return Conversions.convert(sourceOps, input, this);
    }

    /**
     * Validates that the given node is suitable for XML serialization.
     *
     * <p>XML requires exactly one root element. This method checks that the given
     * node is an object (map) node, which will become the root element when serialized.</p>
     *
     * @param node the node to validate, must not be {@code null}
     * @throws IllegalArgumentException if the node is not suitable for XML serialization
     */
    public static void validateForSerialization(@NotNull final JsonNode node) {
        Preconditions.checkNotNull(node, "node must not be null");
        if (!node.isObject()) {
            throw new IllegalArgumentException(
                    "XML serialization requires an object node as root, but got: " + node.getNodeType());
        }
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
     * Copies a tree of the same format, at most {@link #MAX_DEPTH} arrays and objects deep, with {@link TreeCopy}.
     *
     * <p>The copy needs no more stack for a deep tree than for a flat one. An array or object that occurs more than
     * once is copied once per place, up to {@link #MAX_REPEATED_VALUES} values in all; one that contains itself is
     * refused.</p>
     *
     * <p>All other nodes are kept, as {@link JsonNode#deepCopy()} does.</p>
     *
     * @param value the tree
     * @param depth the number of arrays and objects around it
     * @return the copy
     * @throws IllegalArgumentException if arrays and objects are nested deeper than {@link #MAX_DEPTH}, if one of them
     *                                  contains itself, or if the ones that occur more than once would make more than
     *                                  {@link #MAX_REPEATED_VALUES} values again
     */
    @NotNull
    private JsonNode copy(@NotNull final JsonNode value, final int depth) {
        return TreeCopy.copy(new NodeShape(this.nodeFactory), value, depth);
    }

    /**
     * The objects and arrays of Jackson, as {@link TreeCopy} needs them.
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
            ((ObjectNode) object).set(key, value);
        }

        @Override
        public void add(@NotNull final JsonNode array, @NotNull final JsonNode value) {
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
     * debugging, logging, and error messages. It helps distinguish this XML-based
     * implementation from other {@link DynamicOps} implementations like
     * {@code GsonOps} or {@code JacksonJsonOps}.</p>
     *
     * @return the string {@code "JacksonXmlOps"}; never {@code null}
     */
    @Override
    @NotNull
    public String toString() {
        return "JacksonXmlOps";
    }
}
