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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.AbstractConstruct;
import org.yaml.snakeyaml.constructor.Construct;
import org.yaml.snakeyaml.constructor.Constructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Represent;
import org.yaml.snakeyaml.representer.Representer;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Format handler for YAML using the SnakeYAML library.
 *
 * <p>This handler provides YAML parsing and serialization capabilities using
 * SnakeYAML's native Java type representation and integrates with Aether Datafixers
 * via {@link SnakeYamlOps}.</p>
 *
 * <h2>Format Details</h2>
 * <ul>
 *   <li><b>Format ID:</b> {@code yaml-snakeyaml}</li>
 *   <li><b>File Extensions:</b> {@code .yaml}, {@code .yml}</li>
 *   <li><b>Data Type:</b> {@link Object} (native Java types: Map, List, String, Number, Boolean)</li>
 * </ul>
 *
 * <h2>Features</h2>
 * <ul>
 *   <li>Compact serialization via {@link #serialize(Object)}</li>
 *   <li>Pretty-printed serialization via {@link #serializePretty(Object)} with block style</li>
 *   <li>Robust error handling with descriptive messages</li>
 *   <li>Native Java type representation for easy interoperability</li>
 * </ul>
 *
 * <h2>Repeated Values</h2>
 * <p>A YAML alias makes one value appear in many places of the parsed data. When the same text of at least
 * 64 characters, the same binary value of at least 48 bytes, or the same number of about 58 digits or more
 * occurs in several places of the data to write, it is written once with an anchor, and each further place refers
 * to it with an alias, as in the input. The written text therefore stays within a small multiple of the size of the
 * data and does not repeat such a value once per place. Shorter texts and other values, which are short, are written in full at each place.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This handler is thread-safe. New {@link Yaml} instances are created for each
 * serialization operation to ensure thread safety.</p>
 *
 * @author Erik Pförtner
 * @see FormatHandler
 * @see SnakeYamlOps
 * @see YamlJacksonFormatHandler
 * @since 0.5.0
 */
public class YamlSnakeYamlFormatHandler implements FormatHandler<Object> {

    /**
     * The shortest text that is written once and then referred to by aliases when it occurs in several places.
     */
    static final int MIN_SHARED_LENGTH = 64;

    /**
     * The smallest binary value that is written once and then referred to by aliases when it occurs in several
     * places.
     */
    static final int MIN_SHARED_BYTES = 48;

    /**
     * The most characters of an integer that is read, as the text of the scalar: {@value}.
     *
     * <p>SnakeYAML turns an integer into a {@link BigInteger} in a time that grows with the square of its length. A
     * plain scalar of digits that is longer than 1,100 characters is read as a text anyway, so the limit only applies
     * to scalars that are marked {@code !!int}.</p>
     */
    static final int MAX_INTEGER_LENGTH = 4300;

    /**
     * Yaml instance for parsing.
     *
     * <p>Uses default SnakeYAML configuration.</p>
     */
    private final Yaml yaml;

    /**
     * DumperOptions for compact YAML serialization.
     *
     * <p>Uses flow style for compact output.</p>
     */
    private final DumperOptions compactOptions;

    /**
     * DumperOptions for pretty-printed YAML serialization.
     *
     * <p>Uses block style with indentation for human-readable output.</p>
     */
    private final DumperOptions prettyOptions;

    /**
     * Creates a new SnakeYAML format handler with default configuration.
     */
    public YamlSnakeYamlFormatHandler() {
        this.yaml = new Yaml(new LimitedConstructor(new LoaderOptions()));

        this.compactOptions = new DumperOptions();
        this.compactOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);

        this.prettyOptions = new DumperOptions();
        this.prettyOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        this.prettyOptions.setIndent(2);
        this.prettyOptions.setPrettyFlow(true);
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "yaml-snakeyaml"}
     */
    @Override
    @NotNull
    public String formatId() {
        return "yaml-snakeyaml";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@code "YAML format using SnakeYAML"}
     */
    @Override
    @NotNull
    public String description() {
        return "YAML format using SnakeYAML";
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
     * @return {@link SnakeYamlOps#INSTANCE}
     */
    @Override
    @NotNull
    public DynamicOps<Object> ops() {
        return SnakeYamlOps.INSTANCE;
    }

    /**
     * Parses a YAML string into a native Java object representation.
     *
     * <p>This method validates the input and provides descriptive error messages:</p>
     * <ul>
     *   <li>Empty or whitespace-only content throws {@link FormatParseException}</li>
     *   <li>YAML that parses to null throws {@link FormatParseException}</li>
     *   <li>Invalid YAML syntax is wrapped in {@link FormatParseException}</li>
     * </ul>
     *
     * @param content the YAML string to parse, must not be {@code null}
     * @return the parsed Java object (Map, List, String, Number, or Boolean), never {@code null}
     * @throws FormatParseException if the content is empty, parses to null,
     *                              or contains invalid YAML syntax
     */
    @Override
    @NotNull
    public Object parse(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        if (isYamlBlank(content)) {
            throw new FormatParseException("Cannot parse empty or whitespace-only content");
        }
        try {
            final Object result = this.yaml.load(content);
            if (result == null) {
                throw new FormatParseException("YAML parsed to null");
            }
            return result;
        } catch (final Exception e) {
            throw new FormatParseException("Failed to parse YAML: " + ParseErrors.describe(e), e);
        }
    }

    /**
     * Tells whether a text holds nothing but the white space of YAML: spaces, tabs, line breaks and a byte order mark.
     *
     * <p>Other white space of Unicode, such as U+2000 or U+3000, is content in YAML: a plain scalar can consist of
     * it, and the writer writes such a text without quotes. {@link String#isBlank()} would refuse that output.</p>
     *
     * @param content the text; must not be {@code null}
     * @return whether the text holds no YAML content
     */
    static boolean isYamlBlank(@NotNull final String content) {
        for (int i = 0; i < content.length(); i++) {
            final char c = content.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    /**
     * Serializes a Java object to a compact YAML string.
     *
     * <p>The output uses flow style (inline maps and lists) for compact representation. Long texts and binary
     * values that occur in several places are written once, see the class description.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the compact YAML string representation
     */
    @Override
    @NotNull
    public String serialize(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        final Yaml compactYaml = new Yaml(new SharingRepresenter(this.compactOptions), this.compactOptions);
        return compactYaml.dump(data);
    }

    /**
     * Serializes a Java object to a pretty-printed YAML string.
     *
     * <p>The output uses block style with proper indentation for human readability. Long texts and binary
     * values that occur in several places are written once, see the class description.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the formatted YAML string representation
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        final Yaml prettyYaml = new Yaml(new SharingRepresenter(this.prettyOptions), this.prettyOptions);
        return prettyYaml.dump(data);
    }

    /**
     * The constructor of SnakeYAML that {@code new Yaml()} uses, which refuses integers of more than
     * {@link #MAX_INTEGER_LENGTH} characters.
     */
    private static final class LimitedConstructor extends Constructor {

        /**
         * Creates a constructor.
         *
         * @param options the options of the loader
         */
        LimitedConstructor(@NotNull final LoaderOptions options) {
            super(options);
            final Construct integers = this.yamlConstructors.get(Tag.INT);
            this.yamlConstructors.put(Tag.INT, new AbstractConstruct() {
                @Override
                public Object construct(final Node node) {
                    if (node instanceof ScalarNode scalar && scalar.getValue().length() > MAX_INTEGER_LENGTH) {
                        throw new YAMLException("An integer is longer than " + MAX_INTEGER_LENGTH + " characters");
                    }
                    return integers.construct(node);
                }
            });
        }
    }

    /**
     * A representer that gives a long text or binary value that occurs in several places one node, so that it is
     * written once with an anchor and then referred to by aliases.
     *
     * <p>Values are told apart by identity: only the same object in several places is shared, as a YAML alias
     * produces it. SnakeYAML itself shares only lists and maps this way. A representer is used for one document.</p>
     */
    private static final class SharingRepresenter extends Representer {

        /**
         * The node of each long text or binary value written so far.
         */
        private final Map<Object, Node> nodes = new IdentityHashMap<>();

        /**
         * Creates a representer.
         *
         * @param options the options of the document
         */
        SharingRepresenter(@NotNull final DumperOptions options) {
            super(options);
            final Represent text = this.representers.get(String.class);
            final Represent binary = this.representers.get(byte[].class);
            this.representers.put(String.class,
                    data -> share(data, text, ((String) data).length() >= MIN_SHARED_LENGTH));
            this.representers.put(byte[].class,
                    data -> share(data, binary, ((byte[]) data).length >= MIN_SHARED_BYTES));
            final Represent number = this.multiRepresenters.get(Number.class);
            this.multiRepresenters.put(Number.class,
                    data -> share(data, number, isLongNumber((Number) data)));
        }

        /**
         * Tells whether a number is written with at least {@link #MIN_SHARED_LENGTH} characters. Only
         * {@link BigInteger} and {@link BigDecimal} can be that long.
         */
        private static boolean isLongNumber(@NotNull final Number number) {
            if (number instanceof BigInteger big) {
                return big.bitLength() >= MIN_SHARED_LENGTH * 3; // At least about 58 digits
            }
            return number instanceof BigDecimal decimal && decimal.precision() >= MIN_SHARED_LENGTH - 6;
        }

        /**
         * Returns the node of a value, the same node for the same long value.
         */
        @NotNull
        private Node share(@NotNull final Object data, @NotNull final Represent represent, final boolean large) {
            if (!large) {
                return represent.representData(data);
            }
            Node node = this.nodes.get(data);
            if (node == null) {
                node = represent.representData(data);
                this.nodes.put(data, node);
            }
            return node;
        }
    }
}
