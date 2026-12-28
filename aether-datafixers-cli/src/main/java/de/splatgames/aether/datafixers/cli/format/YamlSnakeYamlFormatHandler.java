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
import org.jetbrains.annotations.Nullable;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
 * <p>A YAML alias makes one value appear in many places of the parsed data. Texts, numbers and binary values are
 * written in full at each place, so that readers which do not resolve aliases of such values, such as Jackson, read
 * the output correctly. Only when writing them in full would repeat more than {@value #MAX_REPEATED_CHARACTERS}
 * characters in one document are the values that repeat the most written once with an anchor, and each further place
 * refers to them with an alias, until the rest repeats no more than that. So a short input with many aliases cannot
 * produce an output far larger than the input. Lists and maps that occur in several places are written with anchors
 * and aliases by SnakeYAML itself, as before.</p>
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
     * The most characters that texts, numbers and binary values occurring in several places may repeat in one written
     * document before the ones that repeat the most are written once and referred to by aliases: {@value}.
     */
    static final long MAX_REPEATED_CHARACTERS = 1L << 24;

    /**
     * The shortest written value that counts against {@link #MAX_REPEATED_CHARACTERS}. A shorter value is not longer
     * than an alias that could replace it, about {@code *id001}.
     */
    static final int MIN_COUNTED_LENGTH = 8;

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
     * Tells whether a text holds nothing but the white space of YAML: spaces, tabs, the line breaks of YAML 1.1 (also
     * U+0085, U+2028 and U+2029) and a byte order mark.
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
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r' && c != '\uFEFF' && c != '\u0085' && c != '\u2028'
                    && c != '\u2029') {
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

        final Yaml compactYaml = new Yaml(new SharingRepresenter(this.compactOptions, RepeatedValues.select(data)),
                this.compactOptions);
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

        final Yaml prettyYaml = new Yaml(new SharingRepresenter(this.prettyOptions, RepeatedValues.select(data)),
                this.prettyOptions);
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
     * Writes the values that {@link RepeatedValues#select(Object)} chose once and refers to them with aliases at their
     * further places. All other values are written as by SnakeYAML. A representer is used for one document.
     */
    private static final class SharingRepresenter extends Representer {

        /**
         * The values to write once, by identity.
         */
        private final Set<Object> shared;

        /**
         * The node of each shared value written so far.
         */
        private final Map<Object, Node> nodes = new IdentityHashMap<>();

        /**
         * Creates a representer.
         *
         * @param options the options of the document
         * @param shared  the values to write once, by identity
         */
        SharingRepresenter(@NotNull final DumperOptions options, @NotNull final Set<Object> shared) {
            super(options);
            this.shared = shared;
            if (shared.isEmpty()) {
                return;
            }
            final Represent text = this.representers.get(String.class);
            final Represent binary = this.representers.get(byte[].class);
            final Represent number = this.multiRepresenters.get(Number.class);
            this.representers.put(String.class, data -> share(data, text));
            this.representers.put(byte[].class, data -> share(data, binary));
            this.multiRepresenters.put(Number.class, data -> share(data, number));
        }

        /**
         * Returns the node of a value, the same node at each place of a shared value.
         */
        @NotNull
        private Node share(@NotNull final Object data, @NotNull final Represent represent) {
            if (!this.shared.contains(data)) {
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

    /**
     * Chooses the texts, numbers and binary values of a document that are written once and referred to by aliases.
     */
    static final class RepeatedValues {

        /**
         * Private constructor, this class has only static methods.
         */
        private RepeatedValues() {
            // Static methods only
        }

        /**
         * Chooses the values to write once.
         *
         * <p>The data is walked once for each list, map, set and array, by identity, as SnakeYAML writes one that
         * occurs in several places only once. If the values of at least {@link #MIN_COUNTED_LENGTH} characters take
         * up no more than {@link #MAX_REPEATED_CHARACTERS} characters at all their places, none is chosen, without
         * telling them apart. Otherwise the values are counted by identity, and the ones whose further places take up
         * the most characters are chosen until the further places of the rest take up no more than
         * {@link #MAX_REPEATED_CHARACTERS}.</p>
         *
         * @param data the document
         * @return the chosen values, by identity; empty if nothing is shared
         */
        @NotNull
        static Set<Object> select(@NotNull final Object data) {
            final long[] total = new long[1];
            walk(data, (value, length) -> total[0] += length);
            if (total[0] <= MAX_REPEATED_CHARACTERS) {
                return Collections.emptySet();
            }
            final Map<Object, long[]> counts = new IdentityHashMap<>();
            walk(data, (value, length) -> counts.computeIfAbsent(value, v -> new long[]{0, length})[0]++);
            final List<Map.Entry<Object, long[]>> repeated = new ArrayList<>();
            long excess = 0;
            for (final Map.Entry<Object, long[]> entry : counts.entrySet()) {
                final long further = (entry.getValue()[0] - 1) * entry.getValue()[1];
                if (further > 0) {
                    repeated.add(entry);
                    excess += further;
                }
            }
            repeated.sort(Comparator.comparingLong(
                    (Map.Entry<Object, long[]> entry) -> (entry.getValue()[0] - 1) * entry.getValue()[1]).reversed());
            final Set<Object> shared = Collections.newSetFromMap(new IdentityHashMap<>());
            for (final Map.Entry<Object, long[]> entry : repeated) {
                if (excess <= MAX_REPEATED_CHARACTERS) {
                    break;
                }
                shared.add(entry.getKey());
                excess -= (entry.getValue()[0] - 1) * entry.getValue()[1];
            }
            return shared;
        }

        /**
         * Passes each text, number and binary value of at least {@link #MIN_COUNTED_LENGTH} written characters to
         * the visitor, once for each place at which it is written.
         */
        private static void walk(@NotNull final Object data, @NotNull final Visitor visitor) {
            final Set<Object> walked = Collections.newSetFromMap(new IdentityHashMap<>());
            final Deque<Iterator<?>> open = new ArrayDeque<>();
            visit(data, walked, open, visitor);
            while (!open.isEmpty()) {
                final Iterator<?> children = open.peek();
                if (!children.hasNext()) {
                    open.pop();
                    continue;
                }
                final Object child = children.next();
                if (child instanceof Map.Entry<?, ?> entry) {
                    visit(entry.getKey(), walked, open, visitor);
                    visit(entry.getValue(), walked, open, visitor);
                } else {
                    visit(child, walked, open, visitor);
                }
            }
        }

        /**
         * Opens a list, map, set or array the first time it is reached, or passes a long value to the visitor.
         */
        private static void visit(@Nullable final Object value, @NotNull final Set<Object> walked,
                                  @NotNull final Deque<Iterator<?>> open, @NotNull final Visitor visitor) {
            if (value instanceof Map<?, ?> map) {
                if (walked.add(value)) {
                    open.push(map.entrySet().iterator());
                }
            } else if (value instanceof Collection<?> collection) {
                if (walked.add(value)) {
                    open.push(collection.iterator());
                }
            } else if (value instanceof Object[] array) {
                if (walked.add(value)) {
                    open.push(Arrays.asList(array).iterator());
                }
            } else if (value != null) {
                final long length = writtenLength(value);
                if (length >= MIN_COUNTED_LENGTH) {
                    visitor.visit(value, length);
                }
            }
        }

        /**
         * Estimates the written length of a text, number or binary value, without writing a large number; 0 for
         * other values.
         */
        private static long writtenLength(@NotNull final Object value) {
            if (value instanceof String text) {
                return text.length();
            }
            if (value instanceof byte[] bytes) {
                return (bytes.length + 2L) / 3 * 4;
            }
            if (value instanceof BigInteger big) {
                return (long) (big.bitLength() * 0.30103) + 1;
            }
            if (value instanceof BigDecimal decimal) {
                return decimal.precision() + 2L;
            }
            if (value instanceof Number number) {
                return String.valueOf(number).length();
            }
            return 0;
        }

        /**
         * Receives the values of a walk.
         */
        @FunctionalInterface
        private interface Visitor {

            /**
             * Receives a value at one of its places.
             *
             * @param value  the value
             * @param length its written length
             */
            void visit(@NotNull Object value, long length);
        }
    }
}
