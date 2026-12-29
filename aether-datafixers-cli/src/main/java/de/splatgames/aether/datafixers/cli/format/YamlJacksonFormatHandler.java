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
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.util.JsonParserDelegate;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLParser;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.DumperOptions;

import java.io.IOException;
import java.io.StringWriter;

/**
 * Format handler for YAML using the Jackson Dataformat YAML library.
 *
 * <p>This handler provides YAML parsing and serialization capabilities using
 * {@link YAMLMapper} and integrates with Aether Datafixers via {@link JacksonYamlOps}.</p>
 *
 * <h2>Format Details</h2>
 * <ul>
 *   <li><b>Format ID:</b> {@code yaml-jackson}</li>
 *   <li><b>File Extensions:</b> {@code .yaml}, {@code .yml}</li>
 *   <li><b>Data Type:</b> {@link JsonNode}</li>
 * </ul>
 *
 * <h2>Features</h2>
 * <ul>
 *   <li>Compact serialization via {@link #serialize(JsonNode)}</li>
 *   <li>Pretty-printed serialization via {@link #serializePretty(JsonNode)}</li>
 *   <li>Decimals keep all their digits</li>
 *   <li>Robust error handling with descriptive messages</li>
 *   <li>Full Jackson feature set available for YAML processing</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>This handler is thread-safe. The internal {@link YAMLMapper} instances are
 * configured once and can be safely shared across threads (YAMLMapper is thread-safe
 * after configuration).</p>
 *
 * <h2>When to Use</h2>
 * <p>Prefer this handler over {@link YamlSnakeYamlFormatHandler} when:</p>
 * <ul>
 *   <li>Your project already uses Jackson extensively</li>
 *   <li>You need consistency with other Jackson-based formats (JSON, TOML, XML)</li>
 *   <li>You need advanced Jackson features (streaming, annotations, etc.)</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see FormatHandler
 * @see JacksonYamlOps
 * @see YamlSnakeYamlFormatHandler
 * @since 0.5.0
 */
public class YamlJacksonFormatHandler implements FormatHandler<JsonNode> {

    /**
     * YAMLMapper instance for parsing and compact YAML serialization.
     *
     * <p>With {@link ExactDecimalParser} and {@link DecimalPointGenerator}, decimals keep all their
     * digits, trailing zeros included. The factory is a copy of the one of {@link JacksonYamlOps#INSTANCE},
     * which knows {@code .inf} and {@code .nan}.</p>
     */
    private static final YAMLMapper MAPPER = YAMLMapper.builder(JacksonYamlOps.INSTANCE.mapper().getFactory().copy())
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    /**
     * YAMLMapper instance for pretty-printed YAML serialization.
     *
     * <p>Has the settings of {@link #MAPPER} and {@link SerializationFeature#INDENT_OUTPUT} to
     * produce human-readable output with indentation.</p>
     */
    private static final YAMLMapper MAPPER_PRETTY = YAMLMapper.builder(JacksonYamlOps.INSTANCE.mapper().getFactory().copy())
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    /**
     * YAMLMapper instance for data nested deeper than {@link #MAX_INDENTED_DEPTH} levels.
     *
     * <p>Has the settings of {@link #MAPPER}, but writes lists and maps in flow style on one line. The block style
     * of the other mappers indents every value by its depth, in the compact form too.</p>
     */
    private static final YAMLMapper MAPPER_FLOW = YAMLMapper.builder(
                    ((YAMLFactory) JacksonYamlOps.INSTANCE.mapper().getFactory().copy()).rebuild()
                            .dumperOptions(flowOptions())
                            .build())
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    /**
     * {@inheritDoc}
     *
     * @return {@code "yaml-jackson"}
     */
    @Override
    @NotNull
    public String formatId() {
        return "yaml-jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "YAML format using Jackson"}
     */
    @Override
    @NotNull
    public String description() {
        return "YAML format using Jackson";
    }

    /**
     * {@inheritDoc}
     *
     * @return an array containing {@code "yaml"} and {@code "yml"}
     */
    @Override
    @NotNull
    public String[] fileExtensions() {
        return new String[]{"yaml", "yml"};
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link JacksonYamlOps#INSTANCE}
     */
    @Override
    @NotNull
    public DynamicOps<JsonNode> ops() {
        return JacksonYamlOps.INSTANCE;
    }

    /**
     * Parses a YAML string into a {@link JsonNode}.
     *
     * <p>This method validates the input and provides descriptive error messages:</p>
     * <ul>
     *   <li>Empty or whitespace-only content throws {@link FormatParseException}</li>
     *   <li>YAML that parses to null throws {@link FormatParseException}</li>
     *   <li>A second document throws {@link FormatParseException},
     *       because it would be lost</li>
     *   <li>Invalid YAML syntax, or a number that Java cannot hold, is wrapped in
     *       {@link FormatParseException}</li>
     * </ul>
     *
     * @param content the YAML string to parse, must not be {@code null}
     * @return the parsed {@link JsonNode}, never {@code null}
     * @throws FormatParseException if the content is empty, parses to null, contains invalid YAML syntax, or
     *                              contains an alias such as {@code *id001}, which Jackson would read as the text
     *                              {@code id001}
     */
    @Override
    @NotNull
    public JsonNode parse(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        if (content.isBlank()) {
            throw new FormatParseException("Cannot parse empty or whitespace-only content");
        }
        try (JsonParser parser = new ExactDecimalParser(new NoAliasParser(MAPPER.createParser(content)))) {
            final JsonNode result = MAPPER.readTree(parser);
            if (result == null || result.isNull()) {
                throw new FormatParseException("YAML parsed to null");
            }
            if (parser.nextToken() != null) {
                throw new FormatParseException("YAML has more than one document");
            }
            return result;
        } catch (final IOException | NumberFormatException e) {
            throw new FormatParseException("Failed to parse YAML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a compact YAML string.
     *
     * <p>The output contains minimal whitespace, making it suitable
     * for storage and transmission where size matters. YAML in block style indents every
     * value by its depth, so data nested deeper than {@link #MAX_INDENTED_DEPTH} levels is
     * written in flow style on one line.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the compact YAML string representation
     * @throws RuntimeException if serialization fails (should not happen with valid JsonNode)
     */
    @Override
    @NotNull
    public String serialize(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            return write(Nesting.deeperThan(data, MAX_INDENTED_DEPTH) ? MAPPER_FLOW : MAPPER, data);
        } catch (final IOException e) {
            throw new RuntimeException("Failed to serialize YAML", e);
        }
    }

    /**
     * Serializes a {@link JsonNode} to a pretty-printed YAML string.
     *
     * <p>The output is formatted with indentation for human readability. Data nested deeper
     * than {@link #MAX_INDENTED_DEPTH} levels is written in flow style on one line.</p>
     *
     * @param data the JSON node to serialize, must not be {@code null}
     * @return the formatted YAML string representation
     * @throws RuntimeException if serialization fails (should not happen with valid JsonNode)
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final JsonNode data) {
        Preconditions.checkNotNull(data, "data must not be null");

        try {
            return write(Nesting.deeperThan(data, MAX_INDENTED_DEPTH) ? MAPPER_FLOW : MAPPER_PRETTY, data);
        } catch (final IOException e) {
            throw new RuntimeException("Failed to serialize YAML", e);
        }
    }

    /**
     * Returns the options of the writer for deep data: flow style without line breaks, so that no line is indented.
     *
     * @return new options
     */
    @NotNull
    private static DumperOptions flowOptions() {
        final DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        options.setSplitLines(false);
        options.setPrettyFlow(false);
        options.setIndent(2);
        options.setMaxSimpleKeyLength(1024);
        return options;
    }

    /**
     * Writes data as YAML text.
     *
     * @param mapper the mapper with the settings for the text
     * @param data   the data to write
     * @return the YAML text
     * @throws IOException if the data cannot be written
     */
    @NotNull
    private static String write(@NotNull final YAMLMapper mapper,
                                @NotNull final JsonNode data) throws IOException {
        final StringWriter text = new StringWriter();
        try (JsonGenerator generator = new DecimalPointGenerator(mapper.createGenerator(text), true)) {
            mapper.writeValue(generator, data);
        }
        return text.toString();
    }

    /**
     * Refuses an alias of YAML. Jackson reads an alias such as {@code *id001} as the text {@code id001} and loses the
     * value it refers to; {@code yaml-snakeyaml} reads it.
     */
    private static final class NoAliasParser extends JsonParserDelegate {

        /**
         * Creates the parser.
         *
         * @param delegate the parser of Jackson for YAML
         */
        NoAliasParser(@NotNull final JsonParser delegate) {
            super(delegate);
        }

        @Override
        @Nullable
        public JsonToken nextToken() throws IOException {
            return checked(super.nextToken());
        }

        @Override
        @Nullable
        public JsonToken nextValue() throws IOException {
            return checked(super.nextValue());
        }

        /**
         * Refuses the current token if it is an alias.
         */
        @Nullable
        private JsonToken checked(@Nullable final JsonToken token) throws IOException {
            if (this.delegate instanceof YAMLParser yaml && yaml.isCurrentAlias()) {
                throw new JsonParseException(this, "An alias of YAML cannot be read with yaml-jackson; read the file"
                        + " with yaml-snakeyaml");
            }
            return token;
        }
    }
}
