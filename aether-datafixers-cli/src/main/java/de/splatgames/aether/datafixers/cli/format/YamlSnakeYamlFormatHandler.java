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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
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
 * <p>A YAML alias, or a fix that puts one default map into many entries, makes one list, map or value appear in many
 * places of the data. They are written in full at each place, so that readers which do not resolve aliases, such as
 * Jackson, read the output correctly. Only when the document written in full would be longer than about
 * {@value #MAX_REPEATED_OUTPUT} characters and more than {@value #MAX_SHARED_LIST_GROWTH} times as long as the
 * document written with each of them once, every list and map that occurs in several places is written once with an
 * anchor, and each further place refers to it with an alias. The texts, numbers and binary values that repeat
 * the most are written once as well, until the rest repeats no more than about {@value #MAX_REPEATED_CHARACTERS}
 * characters. So a short input with many aliases cannot produce an output far larger than the input. The written size
 * is estimated from the values, their escapes, separators and indentation, without writing the document.</p>
 *
 * <h2>Reading</h2>
 * <p>A key of a map that is a list or map and contains an alias is refused before SnakeYAML compares the keys of the
 * map, as comparing such keys can take time that grows with the key written out in full. A key that occurs twice in a
 * map keeps its last value.</p>
 *
 * <p>Keys of maps and elements of sets that are lists, maps or sets may hold {@value #MAX_KEY_COLLECTION_VALUES}
 * values together in one document, as Java compares them with each other one by one. Merge keys such as
 * {@code <<: *defaults} may bring {@value #MAX_MERGED_ENTRIES} entries into the maps of one document, or more if they
 * are not more than {@value #MAX_MERGE_GROWTH} times the entries that the document holds without them. A document
 * beyond one of these limits is refused with a {@link FormatParseException} before any value of it is built.</p>
 *
 * <p>At most {@value #MAX_MIXED_KEYS} keys of one map, or elements of one set, may share their hash code when Java
 * cannot order them, see {@link #MAX_MIXED_KEYS}. A document with a map or set beyond that is refused with a
 * {@link FormatParseException} before SnakeYAML puts its keys into the map or set.</p>
 *
 * <h2>Deep Documents</h2>
 * <p>A document nested deeper than {@value OutputShape#MAX_INDENTED_DEPTH} levels is written in flow style on one
 * line, also when pretty output is asked for, as block style would indent each line by its depth.</p>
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
     * The most characters, as estimated, that lists, maps and values occurring in several places may repeat in one
     * written document before they are written once and referred to by aliases: {@value}.
     */
    static final long MAX_REPEATED_CHARACTERS = 1L << 25;

    /**
     * The length, as estimated, up to which a document is always written with its lists and maps in full at each
     * place: {@value}. A longer one is written in full only within {@link #MAX_SHARED_LIST_GROWTH}, as the writer
     * builds the whole document in memory before it writes it.
     */
    static final long MAX_REPEATED_OUTPUT = 1L << 20;

    /**
     * How many times as long as the document with each of its lists and maps written once a document longer than
     * {@link #MAX_REPEATED_OUTPUT} may be when they are written in full at each place: {@value}. Beyond both, they are
     * written once and referred to by aliases.
     */
    static final long MAX_SHARED_LIST_GROWTH = 16;

    /**
     * The shortest written value that can be written once and referred to by aliases. A shorter value is not longer
     * than an alias that could replace it, about {@code *id001}.
     */
    static final int MIN_SHARED_LENGTH = 8;

    /**
     * The characters estimated for the separator and line break around each entry or element.
     */
    static final int SEPARATOR_LENGTH = 3;

    /**
     * The most characters of an integer that is read, as the text of the scalar: {@value}.
     *
     * <p>SnakeYAML turns an integer into a {@link BigInteger} in a time that grows with the square of its length. A
     * plain scalar of digits that is longer than 1,100 characters is read as a text anyway, so the limit only applies
     * to scalars that are marked {@code !!int}.</p>
     */
    static final int MAX_INTEGER_LENGTH = 4300;

    /**
     * The most values that the keys of maps and the elements of sets of one document may hold together when they are
     * lists, maps or sets: {@value}. Each such list, map or set counts as one value, and so does each value within it,
     * at any depth. Java can only compare such keys with each other one by one, so that reading many of them, or long
     * ones, takes the square of their number. A document with more of them is refused with a
     * {@link FormatParseException}. Keys and elements that are texts, numbers, booleans, dates or null are not
     * counted.
     *
     * @since 0.5.2
     */
    static final int MAX_KEY_COLLECTION_VALUES = 1_000;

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
     *
     * @since 0.5.3
     */
    static final int MAX_MIXED_KEYS = 100;

    /**
     * The entries that the merge keys of one document, such as {@code <<: *defaults}, may bring into its maps in any
     * case: {@value}. A merge key copies every entry of the merged map into the merging map, so a few merge keys of a
     * large map make a document many times as large as its text. An entry is written with at least four characters,
     * so this many entries are about {@link #MAX_REPEATED_OUTPUT} characters. Beyond it, {@link #MAX_MERGE_GROWTH}
     * decides.
     *
     * @since 0.5.2
     */
    static final int MAX_MERGED_ENTRIES = (int) (MAX_REPEATED_OUTPUT / 4);

    /**
     * How many times the entries that a document holds without its merge keys the merge keys may bring in, when they
     * bring in more than {@link #MAX_MERGED_ENTRIES}: {@value}. The entries of a document are the entries of its maps
     * and the elements of its lists. A document whose merge keys bring in more than both is refused with a
     * {@link FormatParseException}.
     *
     * @since 0.5.2
     */
    static final int MAX_MERGE_GROWTH = 2;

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
     * DumperOptions for documents nested deeper than {@link OutputShape#MAX_INDENTED_DEPTH} levels: flow style on
     * one line, without indentation.
     */
    private final DumperOptions deepOptions;

    /**
     * Creates a new SnakeYAML format handler with default configuration.
     */
    public YamlSnakeYamlFormatHandler() {
        this.yaml = new Yaml(new LimitedConstructor(new LoaderOptions()));

        this.compactOptions = new DumperOptions();
        this.compactOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);

        this.deepOptions = new DumperOptions();
        this.deepOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.FLOW);
        this.deepOptions.setWidth(Integer.MAX_VALUE);
        this.deepOptions.setSplitLines(false);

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
     *   <li>Keys of maps and elements of sets that are lists, maps or sets and hold more than
     *       {@value #MAX_KEY_COLLECTION_VALUES} values together, themselves included, throw
     *       {@link FormatParseException}</li>
     *   <li>Merge keys such as {@code <<: *defaults} that bring more than {@value #MAX_MERGED_ENTRIES} entries into
     *       the maps of the document, and more than {@value #MAX_MERGE_GROWTH} times the entries that it holds
     *       without them, throw {@link FormatParseException}</li>
     *   <li>A map or set with more than {@value #MAX_MIXED_KEYS} keys or elements of one hash code that Java cannot
     *       order, see {@link #MAX_MIXED_KEYS}, throws {@link FormatParseException}</li>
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
     * values that occur in several places are written once, see the class description.
     * {@link SnakeYamlOps#NULL} is written as {@code null}.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the compact YAML string representation
     */
    @Override
    @NotNull
    public String serialize(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        return dump(data, RepeatedValues.plan(data, false), this.compactOptions);
    }

    /**
     * Serializes a Java object to a pretty-printed YAML string.
     *
     * <p>The output uses block style with proper indentation for human readability. Long texts and binary
     * values that occur in several places are written once, see the class description.
     * {@link SnakeYamlOps#NULL} is written as {@code null}.</p>
     *
     * @param data the Java object to serialize, must not be {@code null}
     * @return the formatted YAML string representation
     */
    @Override
    @NotNull
    public String serializePretty(@NotNull final Object data) {
        Preconditions.checkNotNull(data, "data must not be null");

        return dump(data, RepeatedValues.plan(data, true), this.prettyOptions);
    }

    /**
     * Writes a document as planned, in flow style on one line if it is deep.
     */
    @NotNull
    private String dump(@NotNull final Object data, @NotNull final Plan plan, @NotNull final DumperOptions options) {
        final DumperOptions used = plan.deep() ? this.deepOptions : options;
        return new Yaml(new SharingRepresenter(used, plan), used).dump(data);
    }

    /**
     * The constructor of SnakeYAML that {@code new Yaml()} uses, which refuses integers of more than
     * {@link #MAX_INTEGER_LENGTH} characters, keys of maps that are lists or maps containing an alias, keys and set
     * elements that are lists, maps or sets beyond {@link #MAX_KEY_COLLECTION_VALUES} values, and merge keys that bring
     * in more entries than {@link #MAX_MERGED_ENTRIES} and {@link #MAX_MERGE_GROWTH} allow. It checks each document
     * against these limits before it builds the values.
     */
    private static final class LimitedConstructor extends Constructor {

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

        /**
         * Builds the value of a node as SnakeYAML does. The first call for a document checks the whole document
         * with {@link #checkDocument(Node)} before any value of it is built.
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
         * <p>SnakeYAML puts every key into a {@link java.util.HashMap}. Lists, maps and sets with equal hash codes are
         * easy to write, and Java cannot order them, so each new key is compared with all the others, value by value.
         * The time for this grows with the number of such keys times the values in them, which is why both together
         * are limited by {@link #MAX_KEY_COLLECTION_VALUES}.</p>
         *
         * <p>Each list and map is walked once, by identity, with a stack of its own. A key with an alias is refused
         * here by {@link #checkKey(Node)} before its values are counted: it can stand for far more values than its
         * text has.</p>
         *
         * @param root the root node of the document
         * @throws YAMLException if the keys and elements that are lists, maps or sets hold more than
         *                       {@link #MAX_KEY_COLLECTION_VALUES} values, or one of them contains an alias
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
                            checkKey(key);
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
         * Counts the entries that the merge keys of a map bring in, then lets SnakeYAML resolve them.
         *
         * <p>The entries of the maps that the merge keys of this map name are counted for the whole document, before
         * SnakeYAML copies them into this map: each named map with all its entries, also when it is named twice or
         * this map replaces some of them, and the maps that those maps merge in turn. A document whose merge keys
         * bring in more than {@link #MAX_MERGED_ENTRIES} entries and more than {@link #MAX_MERGE_GROWTH} times the
         * entries that it holds without them is refused here. The limits for values that occur in several places
         * do not see these copies, as each merge makes a map of its own.</p>
         *
         * @param node            the map
         * @param forceStringKeys whether all keys must be text
         * @throws YAMLException if the merge keys of the document bring in too many entries
         */
        @Override
        protected void flattenMapping(@NotNull final MappingNode node, final boolean forceStringKeys) {
            final Set<MappingNode> maps = Collections.newSetFromMap(new IdentityHashMap<>());
            final Deque<MappingNode> open = new ArrayDeque<>();
            open.push(node);
            maps.add(node);
            long merged = 0;
            while (!open.isEmpty()) {
                final MappingNode map = open.pop();
                for (final NodeTuple tuple : map.getValue()) {
                    if (!Tag.MERGE.equals(tuple.getKeyNode().getTag())) {
                        continue;
                    }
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
         * Builds the keys of a map or the elements of a set, and refuses them if more than {@link #MAX_MIXED_KEYS}
         * of them share one hash code while they are not all of one type, or of a type without an order. SnakeYAML
         * builds the keys itself right after this check, takes the values built here, and puts them into a
         * {@link HashMap}: such keys with one hash code cannot be ordered there, so each put compares the new key
         * with all the others. Keys that are lists or maps are trees without aliases, see {@link #checkKey(Node)}.
         *
         * @param node the map or set, for the position in the message
         * @param maps the maps whose keys go into it: the map itself and the maps that its merge keys name
         * @param kind {@code "map"} or {@code "set"}, for the message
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

        @Override
        protected void constructMapping2ndStep(final MappingNode node, final Map<Object, Object> mapping) {
            checkKeys(node);
            super.constructMapping2ndStep(node, mapping);
        }

        @Override
        protected void constructSet2ndStep(final MappingNode node, final Set<Object> set) {
            checkKeys(node);
            checkMixedKeys(node, List.of(node), "set");
            super.constructSet2ndStep(node, set);
        }

        /**
         * Refuses a key of the map that is a list or map and contains an alias, before SnakeYAML hashes and compares
         * the keys.
         *
         * @throws YAMLException if a key is such a list or map
         */
        private static void checkKeys(@NotNull final MappingNode node) {
            for (final NodeTuple tuple : node.getValue()) {
                final Node key = tuple.getKeyNode();
                if (!(key instanceof ScalarNode)) {
                    checkKey(key);
                }
            }
        }

        /**
         * Refuses a key that is a list or map and contains an alias. An alias refers to a node with an anchor, so the
         * walk stops at the first node with an anchor; a key without one is a tree, and the walks over all keys of a
         * document visit each node once.
         *
         * @param key the key, a list or map
         * @throws YAMLException if the key contains an alias
         */
        private static void checkKey(@NotNull final Node key) {
            final Deque<Node> open = new ArrayDeque<>();
            open.push(key);
            while (!open.isEmpty()) {
                final Node next = open.pop();
                if (next.getAnchor() != null) {
                    throw new YAMLException("A key of a map that is a list or map contains an alias");
                }
                if (next instanceof SequenceNode sequence) {
                    sequence.getValue().forEach(open::push);
                } else if (next instanceof MappingNode mapping) {
                    for (final NodeTuple entry : mapping.getValue()) {
                        open.push(entry.getKeyNode());
                        open.push(entry.getValueNode());
                    }
                }
            }
        }
    }

    /**
     * How a document is written.
     *
     * @param deep   whether it is nested deeper than {@link OutputShape#MAX_INDENTED_DEPTH} levels, or contains itself
     * @param expand whether lists and maps that occur in several places are written in full at each place
     * @param shared the texts, numbers and binary values to write once, by identity
     */
    record Plan(boolean deep, boolean expand, @NotNull Set<Object> shared) {
    }

    /**
     * Writes a document as {@link RepeatedValues#plan(Object, boolean)} planned it: lists and maps that occur in
     * several places in full at each place, or once with an anchor as SnakeYAML does, and the chosen values once.
     * A representer is used for one document.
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
         * @param plan    how to write the document
         */
        SharingRepresenter(@NotNull final DumperOptions options, @NotNull final Plan plan) {
            super(options);
            // The null of SnakeYamlOps, which a migration puts where the data held null, is written as null, not as
            // an object of its class
            this.representers.put(SnakeYamlOps.NULL.getClass(), data -> representScalar(Tag.NULL, "null"));
            this.shared = plan.shared();
            if (plan.expand()) {
                // SnakeYAML remembers each list and map it wrote and refers to it at further places; forget it instead
                for (final Class<?> type : List.of(Map.class, List.class, Set.class, Object[].class)) {
                    final Represent represent = this.multiRepresenters.get(type);
                    if (represent != null) {
                        this.multiRepresenters.put(type, data -> {
                            final Node node = represent.representData(data);
                            this.representedObjects.remove(data);
                            return node;
                        });
                    }
                }
            }
            if (this.shared.isEmpty()) {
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
     * Plans how a document is written: whether it is deep, whether lists and maps that occur in several places are
     * written in full, and which texts, numbers and binary values are written once.
     */
    static final class RepeatedValues {

        /**
         * A value larger than any estimate, which sums stop at.
         */
        static final long UNBOUNDED = Long.MAX_VALUE / 4;

        /**
         * Private constructor, this class has only static methods.
         */
        private RepeatedValues() {
            // Static methods only
        }

        /**
         * Plans how to write a document.
         *
         * <p>Each list, map, set and array is measured once, by identity, also when it occurs in many places: the
         * size it would take up written in full, its lines, its indentation and its depth. If writing every list and
         * map in full at each place gives a document of at most {@link #MAX_REPEATED_OUTPUT} characters, or of at most
         * {@link #MAX_SHARED_LIST_GROWTH} times the document written with each of them once, all are written in full;
         * otherwise each list and map that occurs in several places is written once. This is decided before SnakeYAML
         * builds any node of the document. Then the values are counted by identity, at their places in the lists and
         * maps written once: the ones whose further places take up the most characters are chosen until the further
         * places of the rest, together with the characters repeated by lists and maps written in full, take up no more
         * than
         * {@link #MAX_REPEATED_CHARACTERS}.</p>
         *
         * @param data   the document
         * @param pretty whether the document is written in block style, with indentation
         * @return the plan; never {@code null}
         */
        @NotNull
        static Plan plan(@NotNull final Object data, final boolean pretty) {
            final Sizes sizes = Sizes.measure(data);
            final boolean deep = sizes.height > OutputShape.MAX_INDENTED_DEPTH;
            final boolean indented = pretty && !deep;
            final long total = sizes.written(data, indented);
            final long once = indented ? sizes.onceIndented : sizes.once;
            final long containers = total - once;
            final boolean inFull = total <= MAX_REPEATED_OUTPUT
                    || total / MAX_SHARED_LIST_GROWTH <= once;
            if (!sizes.cyclic && inFull) {
                return new Plan(deep, true, select(data, MAX_REPEATED_CHARACTERS - containers));
            }
            return new Plan(deep, false, select(data, MAX_REPEATED_CHARACTERS));
        }

        /**
         * Chooses the values to write once, so that their further places in the lists and maps written once take up
         * no more than the given characters.
         */
        @NotNull
        private static Set<Object> select(@NotNull final Object data, final long budget) {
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
            if (excess <= budget) {
                return Collections.emptySet();
            }
            repeated.sort(Comparator.comparingLong(
                    (Map.Entry<Object, long[]> entry) -> (entry.getValue()[0] - 1) * entry.getValue()[1]).reversed());
            final Set<Object> shared = Collections.newSetFromMap(new IdentityHashMap<>());
            for (final Map.Entry<Object, long[]> entry : repeated) {
                if (excess <= budget) {
                    break;
                }
                shared.add(entry.getKey());
                excess -= (entry.getValue()[0] - 1) * entry.getValue()[1];
            }
            return shared;
        }

        /**
         * Passes each text, number and binary value that is long enough to be shared to the visitor, once for each
         * place at which it is written when each list and map is written once, with its length and separator.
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
            final Iterator<?> children = children(value);
            if (children != null) {
                if (walked.add(value)) {
                    open.push(children);
                }
            } else if ((value instanceof CharSequence || value instanceof Number || value instanceof byte[])) {
                final long length = writtenLength(value);
                if (length >= MIN_SHARED_LENGTH) {
                    visitor.visit(value, length + SEPARATOR_LENGTH);
                }
            }
        }

        /**
         * Returns the entries or elements of a list, map, set or array; {@code null} for any other value.
         */
        @Nullable
        static Iterator<?> children(@Nullable final Object value) {
            if (value instanceof Map<?, ?> map) {
                return map.entrySet().iterator();
            }
            if (value instanceof Collection<?> collection) {
                return collection.iterator();
            }
            if (value instanceof Object[] array) {
                return Arrays.asList(array).iterator();
            }
            return null;
        }

        /**
         * The length estimated for a value of a kind that the representer writes in its own way, such as an object
         * that it writes as a bean.
         */
        private static final long OTHER_LENGTH = 16;

        /**
         * Estimates the written length of a value that is no list, map, set or array, without writing a large
         * number or calling {@code toString} on an object of an unknown kind: a text with its quotes and escapes,
         * the Base64 text of a binary value, the text of numbers, booleans, characters and enums, and a fixed
         * length for others.
         */
        static long writtenLength(@Nullable final Object value) {
            if (value == null) {
                return 4;
            }
            if (value instanceof CharSequence text) {
                long escapes = 0;
                for (int i = 0; i < text.length(); i++) {
                    final char c = text.charAt(i);
                    if (c < 0x20 || c >= 0x7F && c < 0xA0 || c == '"' || c == '\\') {
                        escapes += 5; // Such as \x01 or \u0085 in a quoted text
                    }
                }
                return text.length() + (escapes > 0 ? escapes + 2 : 0);
            }
            if (value instanceof byte[] bytes) {
                return (bytes.length + 2L) / 3 * 4 + 9; // With the tag !!binary
            }
            if (value instanceof BigInteger big) {
                return (long) (big.bitLength() * 0.30103) + 1;
            }
            if (value instanceof BigDecimal decimal) {
                return decimal.precision() + 2L;
            }
            if (value instanceof java.util.Date) {
                return 30;
            }
            if (value instanceof Number || value instanceof Boolean || value instanceof Character
                    || value instanceof Enum<?>) {
                return String.valueOf(value).length();
            }
            return OTHER_LENGTH; // Such as an object written as a bean: estimated without building its text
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

    /**
     * The sizes of the lists, maps, sets and arrays of a document, each measured once by identity.
     *
     * <p>For each of them: {@code size}, the characters it takes up written in full without indentation;
     * {@code lines}, its entries and elements written in full, nested ones included; {@code indent}, the indentation
     * of those lines relative to its own level, two characters for each level. Written in full at depth {@code d},
     * it takes up {@code size + 2 * d * lines + indent} characters in block style. Sums stop at a bound far above
     * any limit.</p>
     */
    static final class Sizes {

        /**
         * The measures of each list, map, set and array: size, lines, indentation and height; a height of -1 while it
         * is being measured.
         */
        private final Map<Object, long[]> measures = new IdentityHashMap<>();

        /**
         * Stands for no pending value of an entry, as {@code null} is a value.
         */
        private static final Object NONE = new Object();

        /**
         * The deepest nesting of lists and maps, the root counted as one.
         */
        long height;

        /**
         * Whether a list or map contains itself.
         */
        boolean cyclic;

        /**
         * The characters of the document if each list and map is written once, without indentation.
         */
        long once;

        /**
         * The characters of the document if each list and map is written once, with the indentation of the place it
         * is reached at first.
         */
        long onceIndented;

        /**
         * Measures a document.
         */
        @NotNull
        static Sizes measure(@NotNull final Object data) {
            final Sizes sizes = new Sizes();
            if (RepeatedValues.children(data) != null) {
                sizes.run(data);
            }
            return sizes;
        }

        /**
         * Returns the characters of the document written in full.
         */
        long written(@NotNull final Object data, final boolean indented) {
            final long[] m = this.measures.get(data);
            if (m == null) {
                return RepeatedValues.writtenLength(data);
            }
            return indented ? add(m[0], m[2]) : m[0];
        }

        /**
         * Walks the lists and maps once each, after their children, without recursion.
         */
        private void run(@NotNull final Object root) {
            final Deque<Frame> open = new ArrayDeque<>();
            open(open, root, 0);
            while (!open.isEmpty()) {
                final Frame frame = open.peek();
                if (frame.pendingValue != NONE) {
                    final Object value = frame.pendingValue;
                    frame.pendingValue = NONE;
                    if (!leafOrKnown(frame, value)) {
                        open(open, value, frame.depth + 1);
                    }
                    continue;
                }
                if (!frame.children.hasNext()) {
                    open.pop();
                    final long[] m = this.measures.get(frame.source);
                    m[0] = add(frame.size, 2);
                    m[1] = frame.lines;
                    m[2] = frame.indent;
                    m[3] = frame.height;
                    this.height = Math.max(this.height, frame.height);
                    final Frame parent = open.peek();
                    if (parent != null) {
                        addChild(parent, frame.source);
                    }
                    continue;
                }
                final Object child = frame.children.next();
                frame.lines = add(frame.lines, 1);
                frame.size = add(frame.size, SEPARATOR_LENGTH);
                this.once = add(this.once, SEPARATOR_LENGTH);
                this.onceIndented = add(this.onceIndented, SEPARATOR_LENGTH + 2L * frame.depth);
                final Object first;
                if (child instanceof Map.Entry<?, ?> entry) {
                    frame.pendingValue = entry.getValue();
                    first = entry.getKey();
                } else {
                    first = child;
                }
                if (!leafOrKnown(frame, first)) {
                    open(open, first, frame.depth + 1);
                }
            }
        }

        /**
         * Adds a value that is no list or map, or a list or map measured before, to a frame.
         *
         * @return whether it was added; {@code false} for a list or map that is measured next
         */
        private boolean leafOrKnown(@NotNull final Frame frame, @Nullable final Object child) {
            if (RepeatedValues.children(child) == null) {
                final long length = RepeatedValues.writtenLength(child);
                frame.size = add(frame.size, length);
                this.once = add(this.once, length);
                this.onceIndented = add(this.onceIndented, length);
                return true;
            }
            final long[] m = this.measures.get(child);
            if (m == null) {
                return false;
            }
            if (m[3] < 0) {
                this.cyclic = true; // Still being measured: it contains itself
                frame.height = RepeatedValues.UNBOUNDED;
                frame.size = RepeatedValues.UNBOUNDED;
                return true;
            }
            addChild(frame, child);
            return true;
        }

        /**
         * Adds a measured list or map to a frame.
         */
        private void addChild(@NotNull final Frame frame, @NotNull final Object child) {
            final long[] m = this.measures.get(child);
            if (m[3] < 0) {
                return; // Contains itself, see leafOrKnown
            }
            frame.size = add(frame.size, m[0]);
            frame.lines = add(frame.lines, m[1]);
            frame.indent = add(frame.indent, add(m[2], 2 * m[1]));
            frame.height = Math.max(frame.height, add(m[3], 1));
        }

        /**
         * Starts to measure a list or map.
         */
        private void open(@NotNull final Deque<Frame> open, @NotNull final Object source, final int depth) {
            this.measures.put(source, new long[]{0, 0, 0, -1});
            open.push(new Frame(source, RepeatedValues.children(source), depth));
        }

        /**
         * Adds two sizes, stopping at the bound.
         */
        private static long add(final long a, final long b) {
            final long sum = a + b;
            return sum >= RepeatedValues.UNBOUNDED || sum < 0 ? RepeatedValues.UNBOUNDED : sum;
        }

        /**
         * A list or map being measured.
         */
        private static final class Frame {

            final Object source;
            final Iterator<?> children;
            final int depth;
            long size;
            long lines;
            long indent;
            long height = 1;
            Object pendingValue = NONE;

            Frame(@NotNull final Object source, @NotNull final Iterator<?> children, final int depth) {
                this.source = source;
                this.children = children;
                this.depth = depth;
            }
        }
    }
}
