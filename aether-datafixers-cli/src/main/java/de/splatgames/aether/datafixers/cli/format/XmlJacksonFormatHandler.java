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
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.dataformat.xml.XmlFactory;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import org.jetbrains.annotations.NotNull;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * Format handler for XML using the Jackson Dataformat XML library.
 *
 * <p>This handler provides XML parsing and serialization capabilities using
 * {@link XmlMapper} and integrates with Aether Datafixers via {@link JacksonXmlOps}.</p>
 *
 * <h2>Format Details</h2>
 * <ul>
 *   <li><b>Format ID:</b> {@code xml-jackson}</li>
 *   <li><b>File Extensions:</b> {@code .xml}</li>
 *   <li><b>Data Type:</b> {@link JsonNode}</li>
 * </ul>
 *
 * <h2>Features</h2>
 * <ul>
 *   <li>XML parsing and serialization via Jackson's XML module</li>
 *   <li>Compact serialization via {@link #serialize(JsonNode)}</li>
 *   <li>Pretty-printed serialization via {@link #serializePretty(JsonNode)}</li>
 *   <li>Robust error handling with descriptive messages</li>
 *   <li>Full Jackson feature set available for XML processing</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>This handler is thread-safe. The internal {@link XmlMapper} instances are
 * configured once and can be safely shared across threads (XmlMapper is thread-safe
 * after configuration).</p>
 *
 * <h2>XML-Specific Considerations</h2>
 * <p>XML has some structural requirements that differ from JSON and YAML:</p>
 * <ul>
 *   <li>XML requires a single root element</li>
 *   <li>Element names must follow XML naming conventions</li>
 *   <li>Array elements may be wrapped in container elements depending on configuration</li>
 *   <li>Attributes are read as fields and written as child elements</li>
 *   <li>The data does not hold the name of the root element. {@link #serialize(JsonNode, String, boolean)}
 *       takes it from the source text; the other two methods write {@code <ObjectNode>}</li>
 *   <li>Attributes, namespaces, and the prefix of the root element are lost</li>
 *   <li>An element with both text and attributes or child elements, such as
 *       {@code <name lang="de">Al</name>}, can be read but not written: Jackson stores its text
 *       under an empty field name, which is no element name. All serialize methods reject such
 *       data with an {@link IllegalArgumentException} instead of writing broken XML</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see FormatHandler
 * @see JacksonXmlOps
 * @since 0.5.0
 */
public class XmlJacksonFormatHandler implements FormatHandler<JsonNode> {

    /**
     * Property of the Woodstox writer that checks element names, which is off by default.
     */
    private static final String VALIDATE_NAMES = "com.ctc.wstx.outputValidateNames";

    /**
     * XmlMapper instance for compact XML serialization.
     *
     * <p>Configured with XXE protection disabled to prevent XML External Entity attacks.</p>
     */
    private static final XmlMapper MAPPER = createSecureMapper(false);

    /**
     * XmlMapper instance for pretty-printed XML serialization.
     *
     * <p>Configured with {@link SerializationFeature#INDENT_OUTPUT} to produce
     * human-readable output with indentation, and XXE protection disabled.</p>
     */
    private static final XmlMapper MAPPER_PRETTY = createSecureMapper(true);

    /**
     * Creates a secure XmlMapper with XXE protection disabled.
     *
     * @param prettyPrint whether to enable indented output
     * @return a configured XmlMapper instance
     */
    @NotNull
    private static XmlMapper createSecureMapper(final boolean prettyPrint) {
        final XMLInputFactory inputFactory = XMLInputFactory.newInstance();
        inputFactory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        inputFactory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        // Reject field names that are no element names, such as "first name"
        final XMLOutputFactory outputFactory = XMLOutputFactory.newInstance();
        if (outputFactory.isPropertySupported(VALIDATE_NAMES)) {
            outputFactory.setProperty(VALIDATE_NAMES, true);
        }

        final XmlMapper.Builder builder = XmlMapper.builder(new XmlFactory(inputFactory, outputFactory));
        if (prettyPrint) {
            builder.enable(SerializationFeature.INDENT_OUTPUT);
        }
        return builder.build();
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "xml-jackson"}
     */
    @Override
    @NotNull
    public String formatId() {
        return "xml-jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "XML format using Jackson"}
     */
    @Override
    @NotNull
    public String description() {
        return "XML format using Jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return an array containing {@code "xml"}
     */
    @Override
    @NotNull
    public String[] fileExtensions() {
        return new String[]{"xml"};
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link JacksonXmlOps#INSTANCE}
     */
    @Override
    @NotNull
    public DynamicOps<JsonNode> ops() {
        return JacksonXmlOps.INSTANCE;
    }

    /**
     * Parses an XML string into a {@link JsonNode}.
     *
     * <p>This method validates the input and provides descriptive error messages:</p>
     * <ul>
     *   <li>Empty or whitespace-only content throws {@link FormatParseException}</li>
     *   <li>XML that parses to null throws {@link FormatParseException}</li>
     *   <li>Invalid XML syntax is wrapped in {@link FormatParseException}</li>
     * </ul>
     *
     * @param content the XML string to parse, must not be {@code null}
     * @return the parsed {@link JsonNode}, never {@code null}
     * @throws FormatParseException if the content is empty, parses to null,
     *                              or contains invalid XML syntax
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
                throw new FormatParseException("XML parsed to null");
            }
            return result;
        } catch (final JsonProcessingException e) {
            throw new FormatParseException("Failed to parse XML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a compact XML string.
     *
     * <p>The output contains minimal whitespace, making it suitable
     * for storage and transmission where size matters.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the compact XML string representation
     * @throws IllegalArgumentException if the data holds an element with both text and
     *                                  attributes or child elements
     * @throws RuntimeException         if serialization fails (e.g., due to XML structural constraints)
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            checkElementNames(data);
            return MAPPER.writeValueAsString(data);
        } catch (final JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize XML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a pretty-printed XML string.
     *
     * <p>The output is formatted with proper indentation for human readability. Data nested
     * deeper than {@link #MAX_INDENTED_DEPTH} levels is written in the compact form.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the formatted XML string representation
     * @throws IllegalArgumentException if the data holds an element with both text and
     *                                  attributes or child elements
     * @throws RuntimeException         if serialization fails (e.g., due to XML structural constraints)
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            checkElementNames(data);
            return mapper(data, true).writeValueAsString(data);
        } catch (final JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize XML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} and keeps the name of the root element of the source.
     *
     * <p>Only the local name is kept. Attributes, namespaces, and the prefix of the root
     * element are not taken over.</p>
     *
     * @param data   the JSON node to serialize, must not be {@code null}
     * @param source the XML text from which the data was parsed, must not be {@code null}
     * @param pretty whether to indent the output; data nested deeper than
     *               {@link #MAX_INDENTED_DEPTH} levels is written without indentation
     * @return the XML string representation
     * @throws FormatParseException     if the source has no root element
     * @throws IllegalArgumentException if the data holds an element with both text and
     *                                  attributes or child elements
     * @throws RuntimeException         if serialization fails (e.g., due to XML structural constraints)
     * @since 1.0.0
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data, @NotNull final String source, final boolean pretty) {
        Preconditions.checkNotNull(data, "data must not be null");
        Preconditions.checkNotNull(source, "source must not be null");

        checkElementNames(data);
        try {
            return mapper(data, pretty).writer().withRootName(rootName(source)).writeValueAsString(data);
        } catch (final JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize XML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Chooses the mapper that writes data: the indenting one only for data that is no deeper than
     * {@link #MAX_INDENTED_DEPTH} levels.
     *
     * @param data   the data to write
     * @param pretty whether indented text is asked for
     * @return the mapper
     */
    @NotNull
    private static XmlMapper mapper(@NotNull final JsonNode data, final boolean pretty) {
        return pretty && !Nesting.deeperThan(data, MAX_INDENTED_DEPTH) ? MAPPER_PRETTY : MAPPER;
    }

    /**
     * Reads the local name of the root element.
     *
     * @param source the XML text, must not be {@code null}
     * @return the name of the first element
     * @throws FormatParseException if the text has no root element
     */
    @NotNull
    private static String rootName(@NotNull final String source) {
        try {
            final XMLStreamReader reader = MAPPER.getFactory().getXMLInputFactory()
                    .createXMLStreamReader(new StringReader(source));
            try {
                while (!reader.isStartElement()) {
                    reader.next();
                }
                return reader.getLocalName();
            } finally {
                reader.close();
            }
        } catch (final XMLStreamException e) {
            throw new FormatParseException("Failed to read the XML root element: "
                    + FormatParseException.describe(e), e);
        }
    }

    /**
     * Names the text of an element by its length, not its content.
     *
     * @param text the text node
     * @return such as {@code "a text of 12 characters"}
     */
    @NotNull
    private static String textKind(@NotNull final JsonNode text) {
        return text.isTextual() ? "a text of " + text.textValue().length() + " characters"
                : "a value of type " + text.getNodeType().name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Rejects data with an empty field name at any depth.
     *
     * <p>Jackson stores the text of an element under the empty name if the element has
     * attributes or child elements as well, and would write it as an element without a name.</p>
     *
     * @param data the data to check, must not be {@code null}
     * @throws IllegalArgumentException if a field name is empty
     */
    private static void checkElementNames(@NotNull final JsonNode data) {
        // Without recursion, so that deep data needs no more of the Java stack than flat data
        final Deque<JsonNode> pending = new ArrayDeque<>();
        pending.push(data);
        while (!pending.isEmpty()) {
            final JsonNode node = pending.pop();
            final Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                final Map.Entry<String, JsonNode> field = fields.next();
                if (field.getKey().isEmpty()) {
                    throw new IllegalArgumentException("An element with both text and attributes or child elements"
                            + " cannot be written as XML (" + textKind(field.getValue()) + ")");
                }
                pending.push(field.getValue());
            }
            if (node.isArray()) {
                for (final JsonNode element : node) {
                    pending.push(element);
                }
            }
        }
    }
}
