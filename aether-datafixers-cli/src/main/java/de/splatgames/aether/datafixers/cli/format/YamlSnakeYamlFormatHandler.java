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
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Represent;
import org.yaml.snakeyaml.representer.Representer;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Objects;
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
 * <h2>Decimals</h2>
 * <p>SnakeYAML reads every decimal as a {@code double}. This handler keeps a decimal as {@link BigDecimal} if a
 * {@code double} cannot hold its value, such as {@code 1.0e+20000} or {@code 0.1000000000000000000001}, and
 * writes it back with all its digits. Every other decimal, {@code .inf}, {@code .nan} and {@code -0.0} included,
 * is a {@code double} as before. A decimal whose exponent is beyond the range of {@link BigDecimal}, such as
 * {@code 1.0e-9999999999}, is a {@link FormatParseException} instead of a silent zero or infinity.</p>
 *
 * <h2>Repeated Values</h2>
 * <p>A YAML alias makes one value appear in many places of the parsed data, and so does a migration that writes one
 * value into many entries. Such a value is written in full at each place, as readers without aliases expect it. Only
 * when writing the repeated texts, binary values, numbers and dates in full would add more than
 * {@value #MAX_REPEATED_OUTPUT} characters, and more than the size of the data with each of them written once,
 * are the values that repeat the most written once with an anchor and referred to with an alias at their other
 * places, until the rest stays below this size. The written text therefore stays within a small multiple of the size
 * of the input. The sizes count the written characters: quotes and escape sequences such as {@code \x01} included. A
 * map key is written this way only from {@value #MIN_SHARED_KEY_LENGTH} written characters, and a value only from
 * {@value #MIN_SHARED_LENGTH}, about the length of an anchor and an alias. Equal values that are different objects are
 * always written in full, except dates: the adapters copy a date at each place, so dates with the same time count as
 * one value. A list or map that occurs in several places of the data, such as one behind aliases of the input or a
 * default map that a fix put into many entries, is one object there, as {@link SnakeYamlOps} copies it once. It is
 * written in full at each place as well, so that readers which accept few aliases for lists and maps, as SnakeYAML
 * does by default, can read the file. Only when writing these lists and maps in full would add more than
 * {@value #MAX_REPEATED_OUTPUT} characters to the text with each of them written once, however long that text is,
 * each of them is written once with an anchor instead and referred to with an alias at its other places, as the
 * input wrote it. If that would take more than {@value #MAX_COLLECTION_ALIASES} such aliases, which this handler and
 * other readers refuse to read, they are written in full at each place after all, as long as the written text stays
 * within {@value #MAX_FULL_OUTPUT} characters, which is the length that the reader accepts. Data that fits neither
 * way is not written: {@link #serialize(Object)} and {@link #serializePretty(Object)} throw an
 * {@link IllegalArgumentException}. This happens to a file whose merge keys {@code <<} bring long lists into many
 * maps: each of the lists is one value in all these maps. The handler counts the characters before it writes
 * anything. Indentation adds to them, so a text with such lists and maps in full is measured again when it is
 * written: beyond {@value #MAX_FULL_OUTPUT} characters it is written with anchors after all, or refused if they
 * would need too many aliases. Lines
 * of nested data are indented as well; data nested deeper than
 * {@link FormatHandler#MAX_INDENTED_DEPTH} levels is written on one line.</p>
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
     * The characters that the values which occur in several places may add to the written text, beyond the size of
     * the data with each of them written once. Beyond this size, and beyond the size of the data, the texts, binary
     * values, numbers and dates that repeat the most are written once with an anchor and referred to with aliases.
     * Lists and maps that occur in several places are written once with an anchor as soon as writing them in full
     * would add more than this, whatever the size of the data: each place of a list or map in full costs memory for
     * every value in it.
     */
    public static final int MAX_REPEATED_OUTPUT = 1_048_576;

    /**
     * The most aliases of lists and maps in one document: the number that SnakeYAML reads by default, and that the
     * reader of this handler accepts. The writer never writes more of them.
     */
    public static final int MAX_COLLECTION_ALIASES = 50;

    /**
     * The most characters of a text in which the lists and maps that occur in several places are written in full at
     * each place although {@link #MAX_REPEATED_OUTPUT} asks for anchors, because the anchors would need more than
     * {@link #MAX_COLLECTION_ALIASES} aliases: the characters of a document that SnakeYAML reads by default, and
     * that the reader of this handler accepts. The written text itself is measured, with its indentation, also
     * when {@link #MAX_REPEATED_OUTPUT} asked for no anchors: beyond this length, lists and maps that occur in
     * several places get anchors if those need no more than {@link #MAX_COLLECTION_ALIASES} aliases, and the data
     * is not written at all otherwise.
     */
    public static final int MAX_FULL_OUTPUT = 3 * MAX_REPEATED_OUTPUT;

    /**
     * The length of the text from which a value that occurs in several places can be written once and then referred
     * to by aliases: an anchor such as {@code &id001 } and an alias such as {@code *id001} are about as long.
     */
    static final int MIN_SHARED_LENGTH = 8;

    /**
     * The length of the text from which a map key that occurs in several places is written once and then referred
     * to by aliases.
     */
    static final int MIN_SHARED_KEY_LENGTH = 64;

    /**
     * The most characters of a whole number that is marked with {@code !!int}. SnakeYAML reads a plain number with
     * many more digits as text, but makes a marked one of any length a {@link BigInteger}. A longer marked number is
     * refused with a {@link FormatParseException}.
     */
    public static final int MAX_INTEGER_LENGTH = 10_000;

    /**
     * The most characters of a decimal that is marked with {@code !!float}: its sign, digits, underscores, point and
     * exponent. SnakeYAML reads a plain number with many more digits as text, but a marked one of any length as a
     * number, which this handler keeps with all its digits. A longer marked decimal is refused with a
     * {@link FormatParseException}, as a whole number beyond {@link #MAX_INTEGER_LENGTH} is.
     */
    public static final int MAX_DECIMAL_LENGTH = MAX_INTEGER_LENGTH;

    /**
     * The most values that the keys of maps and the elements of sets of one document may hold together when they are
     * lists, maps or sets. Each such list, map or set counts as one value, and so does each value within it, at any
     * depth. Java can only compare such keys with each other one by one, so that reading many of them, or long ones,
     * takes the square of their number. A document with more of them is refused with a
     * {@link FormatParseException}. Keys and elements that are texts, numbers, booleans, dates or null are not
     * counted.
     */
    public static final int MAX_KEY_COLLECTION_VALUES = 1_000;

    /**
     * The most keys of one map, or elements of one set, that may share their hash code when Java cannot order them:
     * {@value}. SnakeYAML puts every key into a {@link HashMap}, which orders keys with the same hash code by
     * comparing them. Keys of two types, such as texts and whole numbers, cannot be compared, nor can keys of a type
     * without an order, such as lists; then each new key is compared with all the others, and reading many of them
     * takes the square of their number. A map or set with more of them is refused with a
     * {@link FormatParseException}. Keys of one type with an order and the same hash code, such as texts, and keys
     * that share their hash code with a few others, are read as before. The keys that merge keys bring into a map
     * count for that map.
     *
     * <p>Package-private: the limit is documented, not part of the API.</p>
     */
    static final int MAX_MIXED_KEYS = 100;

    /**
     * The entries that the merge keys of one document, such as {@code <<: *defaults}, may bring into its maps in any
     * case. A merge key copies every entry of the merged map into the merging map, so a few merge keys of a large
     * map make a document many times as large as its text. An entry is written with at least four characters, so
     * this many entries are about {@link #MAX_REPEATED_OUTPUT} characters. Beyond it,
     * {@link #MAX_MERGE_GROWTH} decides.
     */
    public static final int MAX_MERGED_ENTRIES = MAX_REPEATED_OUTPUT / 4;

    /**
     * How many times the entries that a document holds without its merge keys the merge keys may bring in, when
     * they bring in more than {@link #MAX_MERGED_ENTRIES}. The entries of a document are the entries of its maps and
     * the elements of its lists. A document whose merge keys bring in more than both is refused with a
     * {@link FormatParseException}.
     */
    public static final int MAX_MERGE_GROWTH = 2;

    /**
     * The length of a written date with time and milliseconds.
     */
    private static final int DATE_LENGTH = 24;

    /**
     * The length of the tag {@code !!binary} and the marker of its block that SnakeYAML writes before Base64 text.
     */
    private static final int BINARY_TAG_LENGTH = 12;

    /**
     * The decimal digits per bit of a whole number.
     */
    private static final double DIGITS_PER_BIT = 0.30103;

    /**
     * Yaml instance for parsing.
     *
     * <p>Uses the default SnakeYAML configuration, except that decimals a {@code double} cannot hold are read as
     * {@link BigDecimal} (see {@link ExactDecimalConstructor}).</p>
     */
    private final Yaml yaml;

    /**
     * Options for compact serialization.
     *
     * <p>Uses flow style for compact output.</p>
     */
    private final DumperOptions compactOptions;

    /**
     * Options for pretty-printed serialization.
     *
     * <p>Uses block style with indentation for human-readable output.</p>
     */
    private final DumperOptions prettyOptions;

    /**
     * Options for data nested deeper than {@link #MAX_INDENTED_DEPTH} levels, in both forms.
     *
     * <p>Uses flow style on one line: block style indents every value by its depth, and flow style that breaks long
     * lines indents each new line by its depth as well.</p>
     */
    private final DumperOptions deepOptions;

    /**
     * Creates a new SnakeYAML format handler with default configuration.
     */
    public YamlSnakeYamlFormatHandler() {
        this.yaml = new Yaml(new ExactDecimalConstructor());

        final DumperOptions compact = new DumperOptions();
        compact.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        // Without it, text with a control character is written as !!binary and read back as Base64 text
        compact.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        this.compactOptions = compact;

        final DumperOptions pretty = new DumperOptions();
        pretty.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        pretty.setIndent(2);
        pretty.setPrettyFlow(true);
        pretty.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        this.prettyOptions = pretty;

        final DumperOptions deep = new DumperOptions();
        deep.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        deep.setSplitLines(false);
        deep.setNonPrintableStyle(DumperOptions.NonPrintableStyle.ESCAPE);
        this.deepOptions = deep;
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
     *   <li>A map key that is a list or map and holds an alias or an anchor, such as {@code ? [*a, *a]}, throws
     *       {@link FormatParseException}</li>
     *   <li>Keys of maps and elements of sets that are lists, maps or sets and hold more than
     *       {@value #MAX_KEY_COLLECTION_VALUES} values together, themselves included, throw
     *       {@link FormatParseException}</li>
     *   <li>Merge keys such as {@code <<: *defaults} that bring more than {@value #MAX_MERGED_ENTRIES} entries into
     *       the maps of the document, and more than {@value #MAX_MERGE_GROWTH} times the entries that it holds
     *       without them, throw {@link FormatParseException}</li>
     *   <li>A whole number marked with {@code !!int} that has more than {@value #MAX_INTEGER_LENGTH} characters, or
     *       a decimal marked with {@code !!float} that has more than {@value #MAX_DECIMAL_LENGTH}, throws
     *       {@link FormatParseException}</li>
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
     * @throws FormatParseException if the content is empty, parses to null, contains invalid YAML syntax,
     *                              holds a decimal beyond the range of {@link BigDecimal}, or has a map key that
     *                              is a list or map with an alias or an anchor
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
     * <p>The output uses flow style (inline maps and lists) for compact representation. Data nested deeper than
     * {@link #MAX_INDENTED_DEPTH} levels is written on one line, without the breaks of long lines.</p>
     *
     * <p>{@link SnakeYamlOps#NULL} is written as {@code null}. A {@link BigDecimal} is written with all its digits
     * and always with a point, such as {@code 10.0} or {@code 1.0E+20000}, so that it is read as a decimal again.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the compact YAML string representation
     * @throws IllegalArgumentException if lists and maps that occur in several places would need more than
     *                                  {@value #MAX_COLLECTION_ALIASES} aliases and, written in full at each place,
     *                                  more than {@value #MAX_FULL_OUTPUT} characters
     */
    @Override
    @NotNull
    public String serialize(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        return write(data, this.compactOptions);
    }

    /**
     * Serializes a Java object to a pretty-printed YAML string.
     *
     * <p>The output uses block style with proper indentation for human readability. Data nested deeper than
     * {@link #MAX_INDENTED_DEPTH} levels is written in flow style on one line.</p>
     *
     * <p>{@link SnakeYamlOps#NULL} is written as {@code null}. A {@link BigDecimal} is written as by
     * {@link #serialize(Object)}.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the formatted YAML string representation
     * @throws IllegalArgumentException if lists and maps that occur in several places would need more than
     *                                  {@value #MAX_COLLECTION_ALIASES} aliases and, written in full at each place,
     *                                  more than {@value #MAX_FULL_OUTPUT} characters
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        return write(data, this.prettyOptions);
    }

    /**
     * Copies data for the writer as {@link SnakeYamlOps#unwrap(Object)} does, but keeps a list or map that occurs in
     * several places as one object, so that {@link #anchored(Object)} sees the sharing and decides by its own limits
     * whether such a value is written in full at each place or once with an anchor. {@code unwrap} would give each
     * place its own copy as long as the codec's limits allow, which are far larger than the ones of this writer.
     *
     * <p>{@link SnakeYamlOps#wrap(Object)} makes the copy, with each list, map and set once, string keys, and the
     * limits of the codec. This method then replaces {@link SnakeYamlOps#NULL} by {@code null} in the copy, which
     * belongs to this method alone, and visits each list, map and set once, with a stack of its own.</p>
     *
     * @param data the data to write
     * @return the copy with {@code null} for null values, or {@code null} for a null value alone
     */
    @Nullable
    static Object plainShared(@Nullable final Object data) {
        final Object copy = SnakeYamlOps.wrap(data);
        if (copy == SnakeYamlOps.NULL) {
            return null;
        }
        final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        final Deque<Object> next = new ArrayDeque<>();
        next.push(copy);
        while (!next.isEmpty()) {
            final Object value = next.pop();
            if (!(value instanceof Map<?, ?> || value instanceof Collection<?>) || !seen.add(value)) {
                continue;
            }
            if (value instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                final Map<Object, Object> entries = (Map<Object, Object>) map;
                for (final Map.Entry<Object, Object> entry : entries.entrySet()) {
                    if (entry.getValue() == SnakeYamlOps.NULL) {
                        entry.setValue(null);
                    } else {
                        next.push(entry.getValue());
                    }
                    next.push(entry.getKey()); // A key that is a list or map
                }
            } else if (value instanceof List<?> list) {
                @SuppressWarnings("unchecked")
                final ListIterator<Object> elements = ((List<Object>) list).listIterator();
                while (elements.hasNext()) {
                    final Object element = elements.next();
                    if (element == SnakeYamlOps.NULL) {
                        elements.set(null);
                    } else {
                        next.push(element);
                    }
                }
            } else {
                @SuppressWarnings("unchecked")
                final Collection<Object> elements = (Collection<Object>) value;
                final List<Object> inOrder = new ArrayList<>(elements);
                if (inOrder.contains(SnakeYamlOps.NULL)) {
                    inOrder.replaceAll(element -> element == SnakeYamlOps.NULL ? null : element);
                    elements.clear();
                    elements.addAll(inOrder);
                }
                for (final Object element : inOrder) {
                    if (element != null) { // The stack takes no null, and null holds nothing to visit
                        next.push(element);
                    }
                }
            }
        }
        return copy;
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
     * Chooses the options for data: the given ones, or {@link #deepOptions} for data nested deeper than
     * {@link #MAX_INDENTED_DEPTH} levels.
     *
     * @param plain   the data without wrappers, or {@code null} for a document that is only null
     * @param options the options for data that is not so deep
     * @return the options
     */
    @NotNull
    private DumperOptions options(@Nullable final Object plain, @NotNull final DumperOptions options) {
        return plain != null && Nesting.deeperThanCollections(plain, MAX_INDENTED_DEPTH) ? this.deepOptions : options;
    }

    /**
     * Writes one document.
     *
     * <p>{@link #sharing(Object)} counts fewer characters than an indented text has. So if lists and maps that
     * occur in several places were written in full, the written text is measured. A text of more than
     * {@link #MAX_FULL_OUTPUT} characters could not be read again: it is written once more with an anchor for each
     * of them if that takes at most {@link #MAX_COLLECTION_ALIASES} aliases, and is refused otherwise.</p>
     *
     * @param data   the data to write
     * @param wanted the options for data that is not nested deeper than {@link #MAX_INDENTED_DEPTH} levels
     * @return the written document
     * @throws IllegalArgumentException if the data can be written neither with anchors nor in full, see
     *                                  {@link #sharing(Object)}
     */
    @NotNull
    private String write(@NotNull final Object data, @NotNull final DumperOptions wanted) {
        final Object plain = plainShared(data);
        final Sharing sharing = plain == null ? new Sharing(Set.of(), Set.of(), 0) : sharing(plain);
        final DumperOptions options = options(plain, wanted);
        final String written = keepLeadingByteOrderMark(
                new Yaml(new HandlerRepresenter(options, sharing.anchored()), options).dump(plain));
        if (sharing.inFull().isEmpty() || written.codePointCount(0, written.length()) <= MAX_FULL_OUTPUT) {
            return written;
        }
        if (sharing.aliases() > MAX_COLLECTION_ALIASES) {
            throw tooLongInFull(sharing.aliases());
        }
        final Set<Object> anchored = Collections.newSetFromMap(new IdentityHashMap<>());
        anchored.addAll(sharing.anchored());
        anchored.addAll(sharing.inFull());
        return keepLeadingByteOrderMark(new Yaml(new HandlerRepresenter(options, anchored), options).dump(plain));
    }

    /**
     * What {@link #sharing(Object)} decided for one document.
     *
     * @param anchored the values to write once with an anchor, by identity
     * @param inFull   the lists and maps that occur in several places and are written in full at each place, by
     *                 identity; empty if there are none or they are in {@code anchored}
     * @param aliases  the aliases that the lists and maps which occur in several places need when each of them is
     *                 written once
     */
    private record Sharing(@NotNull Set<Object> anchored, @NotNull Set<Object> inFull, long aliases) {
    }

    /**
     * Creates the exception for data that can be written neither with anchors nor in full.
     *
     * @param aliases the aliases that anchors would need
     * @return the exception, with both limits
     */
    @NotNull
    private static IllegalArgumentException tooLongInFull(final long aliases) {
        return new IllegalArgumentException("The lists and maps that occur in several places need " + aliases
                + " aliases, more than the " + MAX_COLLECTION_ALIASES + " that a YAML reader accepts by default, and"
                + " written in full at each place the text has more than " + MAX_FULL_OUTPUT + " characters");
    }

    /**
     * Chooses the values that are written once with an anchor, see {@link #sharing(Object)}.
     *
     * @param data the data to write
     * @return the values, by identity
     * @throws IllegalArgumentException if the data can be written neither with anchors nor in full
     */
    @NotNull
    static Set<Object> anchored(@NotNull final Object data) {
        return sharing(data).anchored();
    }

    /**
     * Chooses the values that are written once with an anchor: none, unless the values that occur in several places
     * would add more than {@link #MAX_REPEATED_OUTPUT} characters and more than the size of the data with each
     * of them written once. Then the values that would add the most are chosen until the rest is below both.
     *
     * <p>The lists and maps that occur in several places are chosen all together, for the whole document, if
     * writing all of them in full at each place would add more than {@link #MAX_REPEATED_OUTPUT} characters to the
     * text with each of them written once. The size of the document does not raise this limit: a place in full
     * costs the writer memory for every value of the list or map, so a few places of a long one are many times the
     * document. This is counted here, before the writer makes its nodes for any place.</p>
     *
     * <p>Each further place of such a list or map becomes an alias. The reader of this handler, like every reader
     * with the defaults of SnakeYAML, refuses a document with more than {@link #MAX_COLLECTION_ALIASES} aliases of
     * lists and maps. So if the anchors would need more, the lists and maps are written in full at each place
     * instead, as long as the text stays within {@link #MAX_FULL_OUTPUT} characters, and otherwise the data is
     * refused: a file that cannot be read again is never written. The count of this method is no more than the
     * written text has, so the caller measures the text with lists and maps in full again when it is written.</p>
     *
     * <p>Lists and maps are walked once each, by identity, with a stack of their own.</p>
     *
     * @param data the data to write
     * @return the values to anchor, the lists and maps to write in full at each place, and the aliases they would
     *         need
     * @throws IllegalArgumentException if the lists and maps that occur in several places would need more than
     *                                  {@link #MAX_COLLECTION_ALIASES} aliases and, written in full at each place,
     *                                  more than {@link #MAX_FULL_OUTPUT} characters
     */
    @NotNull
    private static Sharing sharing(@NotNull final Object data) {
        final Map<Object, long[]> places = new IdentityHashMap<>();
        // Dates are told apart by their time: the adapters copy a date at each place, as it can be changed
        final Map<Date, Date> dates = new HashMap<>();
        final Set<Object> walked = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<Object> sharedCollections = Collections.newSetFromMap(new IdentityHashMap<>());
        final Deque<Object> open = new ArrayDeque<>();
        long once = 0;
        long aliases = 0;
        long nulls = 0;
        open.push(data);
        while (!open.isEmpty()) {
            final Object next = open.pop();
            if (next instanceof Map<?, ?> || next instanceof Iterable<?>) {
                if (!walked.add(next)) {
                    sharedCollections.add(next);
                    aliases++;
                    once += MIN_SHARED_LENGTH;
                    continue;
                }
                if (next instanceof Map<?, ?> map) {
                    for (final Map.Entry<?, ?> entry : map.entrySet()) {
                        once += 2 + place(places, dates, entry.getKey(), MIN_SHARED_KEY_LENGTH);
                        nulls += entry.getValue() == null ? 1 : 0;
                        open.push(entry.getValue() == null ? "" : entry.getValue());
                    }
                } else {
                    for (final Object element : (Iterable<?>) next) {
                        once += 2;
                        nulls += element == null ? 1 : 0;
                        open.push(element == null ? "" : element);
                    }
                }
            } else {
                once += place(places, dates, next, MIN_SHARED_LENGTH);
            }
        }
        long repeated = 0;
        long repeats = 0;
        final List<Map.Entry<Object, long[]>> candidates = new ArrayList<>();
        for (final Map.Entry<Object, long[]> entry : places.entrySet()) {
            final long[] lengthAndCount = entry.getValue();
            if (lengthAndCount[1] > 1) {
                repeated += lengthAndCount[0] * (lengthAndCount[1] - 1);
                repeats += lengthAndCount[1] - 1;
                candidates.add(entry);
            }
        }
        final long allowed = Math.max(MAX_REPEATED_OUTPUT, once);
        final Set<Object> anchored = Collections.newSetFromMap(new IdentityHashMap<>());
        if (!sharedCollections.isEmpty()) {
            // The text with each list and map once and everything else in full at each place, as writtenInFull
            // counts it: a further place of a text or number was counted as an alias above, and null as ""
            final long collectionsOnce = once + repeated - MIN_SHARED_LENGTH * repeats + 2 * nulls;
            final long fullAllowed = collectionsOnce + MAX_REPEATED_OUTPUT;
            if (writtenInFull(data, fullAllowed) > fullAllowed) {
                if (aliases <= MAX_COLLECTION_ALIASES) {
                    anchored.addAll(sharedCollections);
                    sharedCollections.clear();
                } else if (writtenInFull(data, MAX_FULL_OUTPUT) > MAX_FULL_OUTPUT) {
                    throw tooLongInFull(aliases);
                }
            }
        }
        if (repeated <= allowed) {
            return new Sharing(anchored, sharedCollections, aliases);
        }
        candidates.sort(Comparator.comparingLong(
                (Map.Entry<Object, long[]> entry) -> entry.getValue()[0] * (entry.getValue()[1] - 1)).reversed());
        for (final Map.Entry<Object, long[]> candidate : candidates) {
            if (repeated <= allowed) {
                break;
            }
            anchored.add(candidate.getKey());
            repeated -= candidate.getValue()[0] * (candidate.getValue()[1] - 1);
        }
        return new Sharing(anchored, sharedCollections, aliases);
    }

    /**
     * Returns at least the length of the written text of data whose lists and maps are written in full at each place,
     * or more than {@code enough} once it is longer. Each list and map is walked once: its length is remembered by
     * identity for its further places.
     *
     * @param data   the data
     * @param enough the length from which the result need not be exact
     * @return the length, or a number above {@code enough}
     */
    static long writtenInFull(@NotNull final Object data, final long enough) {
        if (!(data instanceof Map<?, ?>) && !(data instanceof Iterable<?>)) {
            return writtenLength(data, enough);
        }
        final Map<Object, Long> lengths = new IdentityHashMap<>();
        final Deque<Object[]> open = new ArrayDeque<>();
        open.push(new Object[] {data, children(data), 0L});
        long done = -1;
        while (true) {
            final Object[] level = Objects.requireNonNull(open.peek());
            long length = (long) level[2];
            if (done >= 0) {
                length = Math.min(enough + 1, length + done);
                done = -1;
            }
            final Iterator<?> children = (Iterator<?>) level[1];
            if (!children.hasNext() || length > enough) {
                open.pop();
                lengths.put(level[0], length);
                if (open.isEmpty()) {
                    return length;
                }
                done = length;
                continue;
            }
            Object child = children.next();
            if (child instanceof Map.Entry<?, ?> entry) {
                final Object key = entry.getKey();
                length += 2 + (key == null ? 4 : key instanceof Map<?, ?> || key instanceof Iterable<?>
                        ? MIN_SHARED_LENGTH : writtenLength(key, enough));
                child = entry.getValue();
            } else {
                length += 2;
            }
            level[2] = length;
            if (child instanceof Map<?, ?> || child instanceof Iterable<?>) {
                final Long known = lengths.get(child);
                if (known != null) {
                    done = known;
                } else {
                    open.push(new Object[] {child, children(child), 0L});
                }
            } else {
                done = child == null ? 4 : writtenLength(child, enough);
            }
        }
    }

    /**
     * Returns the entries of a map or the elements of a list or set.
     */
    @NotNull
    private static Iterator<?> children(@NotNull final Object collection) {
        return collection instanceof Map<?, ?> map ? map.entrySet().iterator() : ((Iterable<?>) collection).iterator();
    }

    /**
     * Notes one place of a value that is no list or map.
     *
     * @param places the length and the number of places of each value that can be anchored
     * @param dates  the first date noted for each time
     * @param given  the value, or {@code null}
     * @param least  the least length of a value that can be anchored at this place
     * @return the characters that the value adds when it is written for the first time or in full, or the length of
     *         an alias when it can be anchored and was noted before
     */
    private static long place(@NotNull final Map<Object, long[]> places, @NotNull final Map<Date, Date> dates,
                              @Nullable final Object given, final int least) {
        final Object value = given instanceof Date date ? dates.computeIfAbsent(date, d -> d) : given;
        if (value == null) {
            return 4;
        }
        if (value instanceof Map<?, ?> || value instanceof Iterable<?>) {
            // A key that is a list or map: it is short, its text was counted when it was read
            return MIN_SHARED_LENGTH;
        }
        final long[] noted = places.get(value);
        if (noted != null) {
            noted[1]++;
            return MIN_SHARED_LENGTH;
        }
        final long length = writtenLength(value, Long.MAX_VALUE);
        if (length < least) {
            return length;
        }
        places.put(value, new long[] {length, 1});
        return length;
    }

    /**
     * Returns at least the length of the written text of a value, without making the text of a long value.
     *
     * <p>A text counts its quotes and the escape sequence of each character that must be escaped, such as
     * {@code \x01} for U+0001; a binary value counts its Base64 text twice, for its tag and the breaks and indentation
     * of its lines.</p>
     *
     * @param value the value
     * @param enough the length from which a text need not be counted further
     * @return the length for a text, binary value, number or date, otherwise a short length; for a text, at most
     *         {@code enough} if the text is longer
     */
    static long writtenLength(@NotNull final Object value, final long enough) {
        if (value instanceof String text) {
            long length = 2;
            for (int i = 0; i < text.length() && length < enough; i++) {
                length += escapedLength(text.charAt(i));
            }
            return Math.min(length, enough);
        }
        if (value instanceof byte[] bytes) {
            return (bytes.length + 2L) / 3 * 8 + BINARY_TAG_LENGTH;
        }
        if (value instanceof BigInteger number) {
            return (long) (number.bitLength() * DIGITS_PER_BIT) + 1;
        }
        if (value instanceof BigDecimal number) {
            return (long) (number.unscaledValue().bitLength() * DIGITS_PER_BIT) + 2;
        }
        if (value instanceof Number number) {
            // A boxed primitive: its text is short
            return number.toString().length();
        }
        if (value instanceof Date) {
            return DATE_LENGTH;
        }
        if (value instanceof Boolean) {
            return "false".length();
        }
        return MIN_SHARED_LENGTH - 1;
    }

    /**
     * Returns the most characters that SnakeYAML writes for one character of a text in double quotes.
     *
     * @param c the character
     * @return 1 for a printable character, 2 for one with a short escape such as {@code \n}, 4 to 6 for one that is
     *         written as its number, such as {@code \x01} for U+0001 or a Unicode escape for U+2028
     */
    private static int escapedLength(final char c) {
        if (c >= ' ' && c <= '~') {
            return c == '"' || c == '\\' ? 2 : 1;
        }
        if (c == '\n' || c == '\t' || c == '\r') {
            return 2;
        }
        if (c < 0xA0) {
            return 4;
        }
        if (Character.isSurrogate(c)) {
            return 5;
        }
        return c == '\u2028' || c == '\u2029' || c == '\uFEFF' || c >= '\uFFFE' ? 6 : 1;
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
     * The constructor of {@code new Yaml()}, with decimals read by {@link #exactDecimal(String, Double)} and whole
     * numbers up to {@link #MAX_INTEGER_LENGTH} characters and marked decimals up to {@link #MAX_DECIMAL_LENGTH}.
     * It checks each document against the limits of this handler before it builds the values.
     */
    private static final class ExactDecimalConstructor extends Constructor {

        /**
         * Creates the constructor with the default loader options, except that a key that occurs twice in a map is
         * not logged: SnakeYAML would write the whole key to the error stream. The last value of the key is kept,
         * as before.
         */
        ExactDecimalConstructor() {
            super(loaderOptions());
            this.yamlConstructors.put(Tag.FLOAT, new ConstructExactFloat());
            this.yamlConstructors.put(Tag.INT, new ConstructLimitedInt());
        }

        /**
         * How many calls of {@link #constructObject(Node)} are running. The call that starts at zero is the one for
         * the root of a document.
         */
        private int constructing;

        /**
         * The entries of the maps and the elements of the lists of the document that is being built, without the
         * entries that merge keys bring in.
         */
        private long ownEntries;

        /**
         * The entries that the merge keys of the document that is being built brought in so far.
         */
        private long mergedEntries;

        /**
         * Builds the value of a node as SnakeYAML does. The first call for a document checks the whole document
         * with {@link #checkDocument(Node)} before any map of it is built.
         *
         * @param node the node
         * @return the value of the node, {@code null} for a null of YAML
         * @throws YAMLException if the document is beyond a limit of this handler
         */
        @Override
        @Nullable
        protected Object constructObject(@NotNull final Node node) {
            if (this.constructing == 0) {
                checkDocument(node);
            }
            this.constructing++;
            try {
                return super.constructObject(node);
            } finally {
                this.constructing--;
            }
        }

        /**
         * Walks the nodes of a document once, before SnakeYAML builds any value, and counts the values of the keys
         * of maps and the elements of sets that are lists, maps or sets. A set is a map without values for
         * SnakeYAML, and an ordered map a list of maps, so the keys of all maps cover them. The walk also counts the
         * entries of the document for {@link #flattenMapping(MappingNode, boolean)}: no merge key was resolved yet.
         *
         * <p>SnakeYAML puts every key into a {@link HashMap}. Lists, maps and sets with equal hash codes are easy to
         * write, and Java cannot order them, so each new key is compared with all the others, value by value. The
         * time for this grows with the number of such keys times the values in them, which is why both together are
         * limited by {@link #MAX_KEY_COLLECTION_VALUES}.</p>
         *
         * <p>Each list and map is walked once, by identity, with a stack of its own. A key with an alias or an
         * anchor is refused here as {@link #flattenMapping(MappingNode, boolean)} does, before its values are
         * counted: it can stand for far more values than its text has.</p>
         *
         * @param root the root node of the document
         * @throws YAMLException if the keys and elements that are lists, maps or sets hold more than
         *                       {@link #MAX_KEY_COLLECTION_VALUES} values, or one of them holds an alias or anchor
         */
        private void checkDocument(@NotNull final Node root) {
            final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            final Deque<Node> open = new ArrayDeque<>();
            // The nodes of keys that are lists, maps or sets: such a key is a tree, each node is counted
            final Deque<Node> inKeys = new ArrayDeque<>();
            int keyValues = 0;
            long entries = 0;
            this.mergedEntries = 0;
            if (!(root instanceof ScalarNode)) {
                open.push(root);
            }
            while (!open.isEmpty() || !inKeys.isEmpty()) {
                final boolean inKey = !inKeys.isEmpty();
                final Node next = inKey ? inKeys.pop() : open.pop();
                if (inKey && ++keyValues > MAX_KEY_COLLECTION_VALUES) {
                    throw new YAMLException("The keys of maps and the elements of sets that are lists, maps or sets"
                            + " hold more than " + MAX_KEY_COLLECTION_VALUES + " values (reached at line "
                            + (next.getStartMark().getLine() + 1) + ", column "
                            + (next.getStartMark().getColumn() + 1) + ")");
                }
                if (next instanceof ScalarNode || !seen.add(next)) {
                    continue;
                }
                if (next instanceof SequenceNode sequence) {
                    entries += sequence.getValue().size();
                    for (final Node element : sequence.getValue()) {
                        if (inKey) {
                            inKeys.push(element);
                        } else if (!(element instanceof ScalarNode)) {
                            open.push(element);
                        }
                    }
                } else if (next instanceof MappingNode mapping) {
                    for (final NodeTuple tuple : mapping.getValue()) {
                        final Node key = tuple.getKeyNode();
                        final Node value = tuple.getValueNode();
                        final boolean merge = Tag.MERGE.equals(key.getTag());
                        if (!merge) {
                            entries++;
                        }
                        if (inKey) {
                            if (!merge) {
                                inKeys.push(key);
                            }
                            inKeys.push(value);
                            continue;
                        }
                        if (!(key instanceof ScalarNode)) {
                            if (holdsReference(key)) {
                                throw referenceInKey(mapping);
                            }
                            inKeys.push(key);
                        }
                        if (merge && value instanceof SequenceNode sources) {
                            // The maps that a merge key names in a list: the list itself is no data
                            for (final Node source : sources.getValue()) {
                                if (!(source instanceof ScalarNode)) {
                                    open.push(source);
                                }
                            }
                        } else if (!(value instanceof ScalarNode)) {
                            open.push(value);
                        }
                    }
                }
            }
            this.ownEntries = entries;
        }

        /**
         * Creates the exception for a key that is a list or map and holds an alias or an anchor.
         *
         * @param map the map with the key
         * @return the exception, with the line and column of the map
         */
        @NotNull
        private static YAMLException referenceInKey(@NotNull final MappingNode map) {
            return new YAMLException("A key of the map at line " + (map.getStartMark().getLine() + 1)
                    + ", column " + (map.getStartMark().getColumn() + 1)
                    + " is a list or map that holds an alias or an anchor");
        }

        /**
         * Returns the default loader options without the log message for a key that occurs twice. The limits for
         * the aliases of lists and maps and for the length of a document are the defaults of SnakeYAML; they are set
         * here because the writer keeps to them.
         *
         * @return the options; never {@code null}
         */
        @NotNull
        private static LoaderOptions loaderOptions() {
            final LoaderOptions options = new LoaderOptions();
            options.setWarnOnDuplicateKeys(false);
            options.setMaxAliasesForCollections(MAX_COLLECTION_ALIASES);
            options.setCodePointLimit(MAX_FULL_OUTPUT);
            return options;
        }

        /**
         * Refuses a map key that is a list or map and holds an alias or an anchor, before SnakeYAML builds the keys
         * of the map and computes their hash codes. Such a key can stand for far more values than its text has,
         * and SnakeYAML would walk all of them for each hash code. The keys of maps that a merge key {@code <<}
         * brings in are checked as well. Keys that are lists or maps without aliases are walked once each.
         *
         * <p>The entries of the maps that the merge keys of this map name are counted for the whole document, before
         * SnakeYAML copies them into this map: each named map with all its entries, also when it is named twice or
         * this map replaces some of them. A document whose merge keys bring in more than
         * {@link #MAX_MERGED_ENTRIES} entries and more than {@link #MAX_MERGE_GROWTH} times the entries that it
         * holds without them is refused here. The limits that follow look at values that occur in several places,
         * and the copies that a merge makes are maps of their own.</p>
         *
         * @param node            the map
         * @param forceStringKeys whether all keys must be text
         * @throws YAMLException if a key is a list or map with an alias or an anchor, or the merge keys of the
         *                       document bring in too many entries
         */
        @Override
        protected void flattenMapping(@NotNull final MappingNode node, final boolean forceStringKeys) {
            final Set<Node> maps = Collections.newSetFromMap(new IdentityHashMap<>());
            final Deque<MappingNode> open = new ArrayDeque<>();
            open.push(node);
            maps.add(node);
            long merged = 0;
            while (!open.isEmpty()) {
                final MappingNode map = open.pop();
                for (final NodeTuple tuple : map.getValue()) {
                    final Node key = tuple.getKeyNode();
                    if (Tag.MERGE.equals(key.getTag())) {
                        final Node value = tuple.getValueNode();
                        final List<Node> sources = value instanceof SequenceNode sequence
                                ? sequence.getValue() : List.of(value);
                        for (final Node source : sources) {
                            if (source instanceof MappingNode mapping) {
                                merged += mapping.getValue().size();
                                if (maps.add(mapping)) {
                                    open.push(mapping);
                                }
                            }
                        }
                    } else if (!(key instanceof ScalarNode) && holdsReference(key)) {
                        throw referenceInKey(map);
                    }
                }
            }
            this.mergedEntries += merged;
            if (this.mergedEntries > MAX_MERGED_ENTRIES
                    && this.mergedEntries > MAX_MERGE_GROWTH * this.ownEntries) {
                throw new YAMLException("The merge keys of the document bring in more than " + MAX_MERGED_ENTRIES
                        + " entries and more than " + MAX_MERGE_GROWTH + " times the " + this.ownEntries
                        + " entries that it holds without them");
            }
            checkMixedKeys(node, maps, "map");
            super.flattenMapping(node, forceStringKeys);
        }

        /**
         * Refuses a set whose elements break {@link #MAX_MIXED_KEYS}, before SnakeYAML puts them into the set.
         *
         * @param node the set, a map without values for SnakeYAML
         * @param set  the set to fill
         * @throws YAMLException if more than {@link #MAX_MIXED_KEYS} elements that Java cannot order share a hash code
         */
        @Override
        protected void constructSet2ndStep(@NotNull final MappingNode node, @NotNull final Set<Object> set) {
            checkMixedKeys(node, List.of(node), "set");
            super.constructSet2ndStep(node, set);
        }

        /**
         * Builds the keys of a map or the elements of a set, and refuses them if more than {@link #MAX_MIXED_KEYS}
         * of them share one hash code while they are not all of one type, or of a type without an order. SnakeYAML
         * builds the keys itself right after this check, takes the values built here, and puts them into a
         * {@link HashMap}: such keys with one hash code cannot be ordered there, so each put compares the new key
         * with all the others.
         *
         * @param node  the map or set, for the position in the message
         * @param maps  the maps whose keys go into it: the map itself and the maps that its merge keys name
         * @param kind  {@code "map"} or {@code "set"}, for the message
         * @throws YAMLException if more than {@link #MAX_MIXED_KEYS} keys that Java cannot order share a hash code
         */
        private void checkMixedKeys(@NotNull final MappingNode node, @NotNull final Collection<? extends Node> maps,
                                    @NotNull final String kind) {
            // For each hash code: the type of its first key, the number of its keys, and whether Java cannot order them
            final Map<Integer, Object[]> byHash = new HashMap<>();
            for (final Node map : maps) {
                for (final NodeTuple tuple : ((MappingNode) map).getValue()) {
                    final Node keyNode = tuple.getKeyNode();
                    if (Tag.MERGE.equals(keyNode.getTag())) {
                        continue;
                    }
                    final Object key = constructObject(keyNode);
                    final Class<?> type = key == null ? Void.class : key.getClass();
                    final Object[] group = byHash.computeIfAbsent(key == null ? 0 : key.hashCode(),
                            hash -> new Object[] {type, 0, false});
                    group[1] = (int) group[1] + 1;
                    if (group[0] != type || key != null && !(key instanceof Comparable<?>)) {
                        group[2] = true;
                    }
                    if ((boolean) group[2] && (int) group[1] > MAX_MIXED_KEYS) {
                        throw new YAMLException("The " + kind + " at line " + (node.getStartMark().getLine() + 1)
                                + ", column " + (node.getStartMark().getColumn() + 1) + " has more than "
                                + MAX_MIXED_KEYS + ("set".equals(kind) ? " elements" : " keys")
                                + " with the same hash code that Java cannot keep apart quickly");
                    }
                }
            }
        }

        /**
         * Tells whether a key that is a list or map, or a node within it, has an anchor, which each alias refers
         * to, or occurs twice. Without both, the key is a tree, and the walk ends after its nodes.
         *
         * @param key the key
         * @return {@code true} if the key holds an alias or an anchor
         */
        private static boolean holdsReference(@NotNull final Node key) {
            final Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            final Deque<Node> open = new ArrayDeque<>();
            open.push(key);
            while (!open.isEmpty()) {
                final Node next = open.pop();
                if (next.getAnchor() != null || !seen.add(next)) {
                    return true;
                }
                if (next instanceof SequenceNode sequence) {
                    sequence.getValue().forEach(open::push);
                } else if (next instanceof MappingNode mapping) {
                    for (final NodeTuple tuple : mapping.getValue()) {
                        open.push(tuple.getKeyNode());
                        open.push(tuple.getValueNode());
                    }
                }
            }
            return false;
        }

        /**
         * Reads a {@code !!int} scalar of at most {@link #MAX_INTEGER_LENGTH} characters.
         */
        private final class ConstructLimitedInt extends ConstructYamlInt {

            @Override
            @NotNull
            public Object construct(@NotNull final Node node) {
                if (node instanceof ScalarNode scalar && scalar.getValue().length() > MAX_INTEGER_LENGTH) {
                    throw new YAMLException("A whole number has more than " + MAX_INTEGER_LENGTH
                            + " characters (line " + (node.getStartMark().getLine() + 1) + ", column "
                            + (node.getStartMark().getColumn() + 1) + ")");
                }
                return super.construct(node);
            }
        }

        /**
         * Reads a {@code !!float} scalar of at most {@link #MAX_DECIMAL_LENGTH} characters.
         */
        private final class ConstructExactFloat extends ConstructYamlFloat {

            @Override
            @NotNull
            public Object construct(@NotNull final Node node) {
                if (node instanceof ScalarNode scalar && scalar.getValue().length() > MAX_DECIMAL_LENGTH) {
                    throw new YAMLException("A decimal has more than " + MAX_DECIMAL_LENGTH
                            + " characters (line " + (node.getStartMark().getLine() + 1) + ", column "
                            + (node.getStartMark().getColumn() + 1) + ")");
                }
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
     *
     * <p>A text, binary value, number or date that {@link #anchored(Object)} chose gets one node, so that it is
     * written once with an anchor and then referred to by aliases. Values are told apart by identity: only the same
     * object in several places is shared, as a YAML alias produces it. SnakeYAML itself shares lists and maps this
     * way; here a list or map gets an anchor only if {@link #anchored(Object)} chose it, and is written in full at
     * each place otherwise. A representer is used for one document.</p>
     */
    private static final class HandlerRepresenter extends Representer {

        /**
         * The node of each anchored value written so far.
         */
        private final Map<Object, Node> shared = new IdentityHashMap<>();

        /**
         * The values to write once with an anchor, by identity.
         */
        private final Set<Object> anchored;

        /**
         * The anchored dates, by their time: each place of a date holds a copy of its own.
         */
        private final Map<Date, Date> dates = new HashMap<>();

        /**
         * The key of the map entry whose key is being represented, or {@code null}.
         */
        @Nullable
        private Object currentKey;

        /**
         * Creates the representer.
         *
         * @param options  the options of the writer
         * @param anchored the values to write once with an anchor, by identity
         */
        HandlerRepresenter(@NotNull final DumperOptions options, @NotNull final Set<Object> anchored) {
            super(options);
            this.anchored = anchored;
            for (final Object value : anchored) {
                if (value instanceof Date date) {
                    this.dates.put(date, date);
                }
            }
            this.representers.put(BigDecimal.class,
                    data -> representScalar(Tag.FLOAT, DecimalPointGenerator.spell((BigDecimal) data, true)));
            this.representers.put(BigInteger.class, this.multiRepresenters.get(Number.class));
            for (final Class<?> type : List.of(String.class, byte[].class, BigInteger.class, BigDecimal.class,
                    Long.class, Integer.class, Short.class, Byte.class, Double.class, Float.class, Date.class)) {
                share(type);
            }
        }

        /**
         * Gives the anchored values of a class one node for all their places.
         */
        private void share(@NotNull final Class<?> type) {
            final Represent represent = Objects.requireNonNull(this.representers.containsKey(type)
                    ? this.representers.get(type)
                    : this.multiRepresenters.get(type == Date.class ? Date.class : Number.class), "represent");
            this.representers.put(type, given -> {
                final Object data = given instanceof Date date ? this.dates.getOrDefault(date, date) : given;
                if (!this.anchored.contains(data)
                        || given == this.currentKey && writtenLength(data, MIN_SHARED_KEY_LENGTH)
                        < MIN_SHARED_KEY_LENGTH) {
                    return represent.representData(given);
                }
                Node node = this.shared.get(data);
                if (node == null) {
                    node = represent.representData(data);
                    this.shared.put(data, node);
                }
                return node;
            });
        }

        /**
         * Represents a map as SnakeYAML does, and notes which value is a key while it is represented.
         *
         * @param tag       the tag of the map
         * @param mapping   the map
         * @param flowStyle the flow style SnakeYAML asks for
         * @return the node of the map
         */
        @Override
        @NotNull
        protected Node representMapping(@NotNull final Tag tag, @NotNull final Map<?, ?> mapping,
                                        @NotNull final DumperOptions.FlowStyle flowStyle) {
            final Object self = this.objectToRepresent;
            final List<NodeTuple> value = new ArrayList<>(mapping.size());
            final MappingNode node = new MappingNode(tag, value, flowStyle);
            this.representedObjects.put(self, node);
            DumperOptions.FlowStyle bestStyle = DumperOptions.FlowStyle.FLOW;
            for (final Map.Entry<?, ?> entry : mapping.entrySet()) {
                final Object outerKey = this.currentKey;
                this.currentKey = entry.getKey();
                final Node nodeKey;
                try {
                    nodeKey = representData(entry.getKey());
                } finally {
                    this.currentKey = outerKey;
                }
                final Node nodeValue = representData(entry.getValue());
                if (!(nodeKey instanceof ScalarNode scalarKey && scalarKey.isPlain())
                        || !(nodeValue instanceof ScalarNode scalarValue && scalarValue.isPlain())) {
                    bestStyle = DumperOptions.FlowStyle.BLOCK;
                }
                value.add(new NodeTuple(nodeKey, nodeValue));
            }
            if (flowStyle == DumperOptions.FlowStyle.AUTO) {
                node.setFlowStyle(this.defaultFlowStyle != DumperOptions.FlowStyle.AUTO ? this.defaultFlowStyle
                        : bestStyle);
            }
            writeInFull(self);
            return node;
        }

        /**
         * Represents a list or set as SnakeYAML does, see {@link #writeInFull(Object)}.
         *
         * @param tag       the tag of the list or set
         * @param sequence  the list or set
         * @param flowStyle the flow style SnakeYAML asks for
         * @return the node of the list or set
         */
        @Override
        @NotNull
        protected Node representSequence(@NotNull final Tag tag, @NotNull final Iterable<?> sequence,
                                         @NotNull final DumperOptions.FlowStyle flowStyle) {
            final Object self = this.objectToRepresent;
            final Node node = super.representSequence(tag, sequence, flowStyle);
            writeInFull(self);
            return node;
        }

        /**
         * Forgets the node of a list or map that was represented, unless {@link #anchored(Object)} chose it, so that
         * its next place gets a node of its own and is written in full. SnakeYAML would give all its places the
         * same node and write it with an anchor and aliases.
         *
         * @param collection the list or map
         */
        private void writeInFull(@NotNull final Object collection) {
            if (!this.anchored.contains(collection)) {
                this.representedObjects.remove(collection);
            }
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
