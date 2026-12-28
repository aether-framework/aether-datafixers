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

import com.fasterxml.jackson.core.io.NumberInput;
import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Representer;

import java.math.BigDecimal;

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
 * <h2>Decimals</h2>
 * <p>SnakeYAML reads every decimal as a {@code double}. This handler keeps a decimal as {@link BigDecimal} if a
 * {@code double} cannot hold its value, such as {@code 1.0e+20000} or {@code 0.1000000000000000000001}, and
 * writes it back with all its digits. Every other decimal, {@code .inf}, {@code .nan} and {@code -0.0} included,
 * is a {@code double} as before. A decimal whose exponent is beyond the range of {@link BigDecimal}, such as
 * {@code 1.0e-9999999999}, is a {@link FormatParseException} instead of a silent zero or infinity.</p>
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
     * The most significant digits a {@code double} can need: {@link Double#toString(double)} writes no more.
     */
    private static final int DOUBLE_DIGITS = 17;

    /**
     * Yaml instance for parsing.
     *
     * <p>Uses the default SnakeYAML configuration, except that decimals a {@code double} cannot hold are read as
     * {@link BigDecimal} (see {@link ExactDecimalConstructor}).</p>
     */
    private final Yaml yaml;

    /**
     * Yaml instance for compact serialization.
     *
     * <p>Uses flow style for compact output.</p>
     */
    private final Yaml compactYaml;

    /**
     * Yaml instance for pretty-printed serialization.
     *
     * <p>Uses block style with indentation for human-readable output.</p>
     */
    private final Yaml prettyYaml;

    /**
     * Creates a new SnakeYAML format handler with default configuration.
     */
    public YamlSnakeYamlFormatHandler() {
        this.yaml = new Yaml(new ExactDecimalConstructor());

        final DumperOptions compactOptions = new DumperOptions();
        compactOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        // Without it, text with a control character is written as !!binary and read back as Base64 text
        compactOptions.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        this.compactYaml = new Yaml(new HandlerRepresenter(compactOptions), compactOptions);

        final DumperOptions prettyOptions = new DumperOptions();
        prettyOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        prettyOptions.setIndent(2);
        prettyOptions.setPrettyFlow(true);
        prettyOptions.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        this.prettyYaml = new Yaml(new HandlerRepresenter(prettyOptions), prettyOptions);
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
     *   <li>Two keys of a map that are the same text, such as {@code 1} and {@code "1"}, throw
     *       {@link FormatParseException}</li>
     *   <li>A decimal with an exponent beyond the range of {@link BigDecimal}, such as {@code 1.0e-9999999999},
     *       throws {@link FormatParseException}</li>
     * </ul>
     *
     * <p>A decimal is a {@link Double} if a {@code double} holds its value exactly, as {@code 1.10} or
     * {@code 4.9e-324} do, and otherwise a {@link BigDecimal} with all its digits, such as
     * {@code 0.1000000000000000000001} or {@code 1.0e+20000}. {@code .inf}, {@code .nan}, {@code -0.0} and
     * every other zero stay a {@link Double}.</p>
     *
     * <p>The result went through {@link SnakeYamlOps#wrap(Object)}: null inside the data is
     * {@link SnakeYamlOps#NULL}, and all keys are strings.</p>
     *
     * @param content the YAML string to parse, must not be {@code null}
     * @return the parsed Java object (Map, List, String, Number, or Boolean), never {@code null}
     * @throws FormatParseException if the content is empty, parses to null, contains invalid YAML syntax, or
     *                              holds a decimal beyond the range of {@link BigDecimal}
     */
    @Override
    @NotNull
    public Object parse(@NotNull final String content) {
        Preconditions.checkNotNull(content, "content must not be null");

        if (isYamlWhiteSpace(content)) {
            throw new FormatParseException("Cannot parse empty or whitespace-only content");
        }
        try {
            final Object result = this.yaml.load(content);
            if (result == null) {
                throw new FormatParseException("YAML parsed to null");
            }
            return SnakeYamlOps.wrap(result);
        } catch (final YAMLException | ClassCastException | IllegalArgumentException e) {
            throw new FormatParseException("Failed to parse YAML: " + FormatParseException.describe(e), e);
        }
    }

    /**
     * Serializes a Java object to a compact YAML string.
     *
     * <p>The output uses flow style (inline maps and lists) for compact representation.</p>
     *
     * <p>{@link SnakeYamlOps#NULL} is written as {@code null}. A {@link BigDecimal} is written with all its digits
     * and always with a point, such as {@code 10.0} or {@code 1.0E+20000}, so that it is read as a decimal again.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the compact YAML string representation
     */
    @Override
    @NotNull
    public String serialize(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        return keepLeadingByteOrderMark(this.compactYaml.dump(SnakeYamlOps.unwrap(data)));
    }

    /**
     * Serializes a Java object to a pretty-printed YAML string.
     *
     * <p>The output uses block style with proper indentation for human readability.</p>
     *
     * <p>{@link SnakeYamlOps#NULL} is written as {@code null}. A {@link BigDecimal} is written as by
     * {@link #serialize(Object)}.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the formatted YAML string representation
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        return keepLeadingByteOrderMark(this.prettyYaml.dump(SnakeYamlOps.unwrap(data)));
    }

    /**
     * Tells whether a text has only the white space of YAML: spaces, tabs, line breaks and byte order marks. Other
     * spaces of Unicode, such as U+2000, are content: a document can be such a text.
     *
     * @param content the text
     * @return {@code true} if it is empty or has only YAML white space
     */
    private static boolean isYamlWhiteSpace(@NotNull final String content) {
        for (int i = 0; i < content.length(); i++) {
            final char c = content.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r' && c != '\n' && c != '\uFEFF') {
                return false;
            }
        }
        return true;
    }

    /**
     * Protects text that starts with U+FEFF at the very start of the document.
     *
     * <p>SnakeYAML writes such a key or value without quotes, and a reader takes the character for a byte
     * order mark and drops it. After an explicit document start, the character is part of the data.</p>
     *
     * @param yaml the written document
     * @return the document, with {@code ---} in front if it starts with U+FEFF
     */
    @NotNull
    private static String keepLeadingByteOrderMark(@NotNull final String yaml) {
        return yaml.startsWith("\uFEFF") ? "---\n" + yaml : yaml;
    }

    /**
     * Reads a decimal as SnakeYAML does, and as {@link BigDecimal} if the {@code double} loses its value.
     *
     * @param text  the scalar without underscores, as the constructor of SnakeYAML reads it
     * @param value the {@code double} that SnakeYAML read from it
     * @return {@code value} if it is exactly the decimal of the text, otherwise the {@link BigDecimal} of the text
     * @throws NumberFormatException if the exponent of the text is beyond the range of {@link BigDecimal}
     */
    @NotNull
    private static Number exactDecimal(@NotNull final String text, @NotNull final Double value) {
        final int digits = significantDigits(text);
        // No plain decimal (.inf, .nan, 1:30.5 in base 60, a tagged text such as 1.5d), or a zero with its sign
        if (digits <= 0 || value.isNaN()) {
            return value;
        }
        final BigDecimal exact;
        try {
            // The parser of Jackson needs less than quadratic time for long digit strings
            exact = NumberInput.parseBigDecimal(text, true);
        } catch (final NumberFormatException e) {
            throw new NumberFormatException("Decimal out of range: a number of " + text.length() + " characters");
        }
        final double number = value;
        if (digits <= DOUBLE_DIGITS && Double.isFinite(number) && number != 0.0
                && new BigDecimal(Double.toString(number)).compareTo(exact) == 0) {
            return value;
        }
        return exact;
    }

    /**
     * Counts the significant digits of a plain decimal, from the first digit that is no zero to the last one.
     *
     * @param text a decimal such as {@code -0.00120e5}
     * @return the count, {@code 0} for a zero, or {@code -1} if the text is no decimal of sign, digits, an
     *         optional point and an optional exponent
     */
    private static int significantDigits(@NotNull final String text) {
        int i = !text.isEmpty() && (text.charAt(0) == '-' || text.charAt(0) == '+') ? 1 : 0;
        int position = 0;
        int first = -1;
        int last = -1;
        boolean point = false;
        for (; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                if (c != '0') {
                    first = first < 0 ? position : first;
                    last = position;
                }
                position++;
            } else if (c == '.' && !point) {
                point = true;
            } else {
                break;
            }
        }
        if (position == 0) {
            return -1;
        }
        if (i < text.length()) {
            if (text.charAt(i) != 'e' && text.charAt(i) != 'E') {
                return -1;
            }
            i++;
            if (i < text.length() && (text.charAt(i) == '-' || text.charAt(i) == '+')) {
                i++;
            }
            final int start = i;
            while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
                i++;
            }
            if (i == start || i < text.length()) {
                return -1;
            }
        }
        return first < 0 ? 0 : last - first + 1;
    }

    /**
     * The constructor of {@code new Yaml()}, with decimals read by {@link #exactDecimal(String, Double)}.
     */
    private static final class ExactDecimalConstructor extends Constructor {

        /**
         * Creates the constructor with the default loader options.
         */
        ExactDecimalConstructor() {
            super(new LoaderOptions());
            this.yamlConstructors.put(Tag.FLOAT, new ConstructExactFloat());
        }

        /**
         * Reads a {@code !!float} scalar.
         */
        private final class ConstructExactFloat extends ConstructYamlFloat {

            @Override
            @NotNull
            public Object construct(@NotNull final Node node) {
                final Object value = super.construct(node);
                final String text = constructScalar((ScalarNode) node).replace("_", "");
                return value instanceof Double number ? exactDecimal(text, number) : value;
            }
        }
    }

    /**
     * Writes text with U+0085, U+2028 or U+2029 in double quotes, and a {@link BigDecimal} with all its digits.
     *
     * <p>YAML counts these characters as line breaks. Without quotes, SnakeYAML writes them raw, in a literal block
     * or a plain key, and a reader turns them into a line feed or a space. In double quotes they are escaped as
     * {@code \\N}, {@code \\L} and {@code \\P}.</p>
     *
     * <p>SnakeYAML writes a {@link BigDecimal} such as {@code 10} as {@code !!float '10'}, and {@code 1E+5} without
     * a point, which a YAML 1.1 reader other than SnakeYAML takes for text. Here a decimal always has a point.</p>
     */
    private static final class HandlerRepresenter extends Representer {

        /**
         * Creates the representer.
         *
         * @param options the options of the writer
         */
        HandlerRepresenter(@NotNull final DumperOptions options) {
            super(options);
            this.representers.put(BigDecimal.class,
                    data -> representScalar(Tag.FLOAT, DecimalPointGenerator.spell((BigDecimal) data, true)));
        }

        @Override
        @NotNull
        protected Node representScalar(@NotNull final Tag tag, @NotNull final String value,
                                       @NotNull final DumperOptions.ScalarStyle style) {
            final boolean unicodeBreak = value.indexOf('\u0085') >= 0 || value.indexOf('\u2028') >= 0
                    || value.indexOf('\u2029') >= 0;
            return super.representScalar(tag, value, unicodeBreak ? DumperOptions.ScalarStyle.DOUBLE_QUOTED : style);
        }
    }
}
