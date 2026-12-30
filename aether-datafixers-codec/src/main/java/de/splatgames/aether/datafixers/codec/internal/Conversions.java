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


package de.splatgames.aether.datafixers.codec.internal;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The conversion between two formats that all adapters share, and the limits of conversions and copies.
 *
 * <p>The conversion keeps its own list of the open lists and maps instead of the Java stack, so that it needs the
 * same small amount of stack for every depth.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are stateless and can be called from any thread, as long as the input is not changed meanwhile.</p>
 *
 * @author Erik Pförtner
 * @see DynamicOps#convertTo(DynamicOps, Object)
 * @since 0.5.1
 */
@ApiStatus.Internal
public final class Conversions {

    /**
     * The deepest nesting of lists and maps that a conversion or copy follows. The adapters publish it as their
     * {@code MAX_DEPTH}.
     */
    public static final int MAX_DEPTH = 65_536;

    /**
     * The most keys of one map, or elements of one set, that a copy or conversion of SnakeYAML data accepts with the
     * same hash code when Java cannot order them: {@value}. See {@link #checkMixedKeys(Iterable, long, boolean)}.
     */
    public static final int MAX_MIXED_KEYS = 100;

    /**
     * The deepest nesting of lists and maps inside a key of a map. A key is put into its map only when it is complete,
     * and the map then asks it for its hash code, which Java collections compute by calling themselves for each
     * level, so a key has a lower limit than the data around it.
     */
    public static final int MAX_KEY_DEPTH = 512;

    /**
     * Private constructor, this class has only static methods.
     */
    private Conversions() {
        // Static methods only
    }

    /**
     * The most characters that the keys of maps which are no texts may take up as text in one conversion: lists and
     * maps that are keys, and keys that are numbers of at least {@link #MIN_COUNTED_KEY_LENGTH} characters.
     */
    public static final int MAX_KEY_TEXT = 10_000_000;

    /**
     * The values that a conversion into a tree of Gson or Jackson may always make from an input in which lists and
     * maps occur more than once: {@value}. {@code SnakeYamlOps} publishes it as its {@code MAX_REPEATED_VALUES}.
     *
     * <p>Such a conversion copies a list or map for each of its places, because programs change a tree of Gson or
     * Jackson in place, and a change at one place must not appear at the others. Before it builds anything, it counts
     * the values that the tree will hold, each list and map, empty ones included, and each value in them, at every
     * place. The tree may hold at most this number of values, or {@link #MAX_REPEAT_FACTOR} times the distinct values
     * of the input if that is more; otherwise the conversion is refused. Conversions into SnakeYAML have no such
     * limit, as one result takes all places of a list or map, and neither have inputs that are trees of Gson or
     * Jackson, whose parsers never share a node.</p>
     */
    public static final int MAX_REPEATED_VALUES = 10_000_000;

    /**
     * How many times the distinct values of its input a conversion into a tree of Gson or Jackson may make, when that
     * is more than {@link #MAX_REPEATED_VALUES}: {@value}. {@code SnakeYamlOps} publishes it as its
     * {@code MAX_REPEAT_FACTOR}.
     */
    public static final int MAX_REPEAT_FACTOR = 4;

    /**
     * The length from which a key that is a number counts against {@link #MAX_KEY_TEXT}.
     */
    public static final int MIN_COUNTED_KEY_LENGTH = 64;

    /**
     * Estimates the length of a number as text without writing it.
     *
     * @param number the number; must not be {@code null}
     * @return the length, or a slightly larger estimate for {@link BigInteger} and {@link BigDecimal}
     */
    public static long textLength(@NotNull final Number number) {
        if (number instanceof BigInteger big) {
            return (long) (big.bitLength() * 0.30103) + 2;
        }
        if (number instanceof BigDecimal decimal) {
            return decimal.precision() + 14L; // Sign, point and exponent
        }
        return number.toString().length();
    }

    /**
     * Checks that a list or map may be followed at a depth.
     *
     * @param depth the number of lists and maps around it
     * @throws IllegalArgumentException if there are already {@link #MAX_DEPTH} of them
     */
    public static void checkDepth(final int depth) {
        if (depth >= MAX_DEPTH) {
            throw new IllegalArgumentException("Lists and maps are nested deeper than " + MAX_DEPTH + " levels");
        }
    }

    /**
     * Checks the depth of a walk that does not tell lists and maps apart by identity.
     *
     * <p>Only when the depth is reached are the open lists and maps compared by identity, to tell a list or map that
     * contains itself from data that is merely too deep. Below the limit, this costs nothing.</p>
     *
     * @param depth the number of lists and maps around the next one
     * @param open  the open lists and maps of the walk
     * @throws IllegalArgumentException if {@code depth} is {@link #MAX_DEPTH} or more: that a list or map contains
     *                                  itself if one of the open ones occurs twice, else that the data is too deep
     */
    public static void checkDepth(final int depth, @NotNull final Iterable<? extends Copies.Open> open) {
        if (depth < MAX_DEPTH) {
            return;
        }
        final Map<Object, Boolean> seen = new IdentityHashMap<>();
        for (final Copies.Open level : open) {
            if (seen.put(level.source(), Boolean.TRUE) != null) {
                throw containsItself();
            }
        }
        checkDepth(depth);
    }

    /**
     * Checks that a list or map may be followed inside a key of a map.
     *
     * @param keyDepth the number of lists and maps of the key around it, itself included
     * @throws IllegalArgumentException if there are more than {@link #MAX_KEY_DEPTH} of them
     */
    public static void checkKeyDepth(final int keyDepth) {
        if (keyDepth > MAX_KEY_DEPTH) {
            throw new IllegalArgumentException("A key of a map holds lists and maps nested deeper than "
                    + MAX_KEY_DEPTH + " levels");
        }
    }

    /**
     * Refuses the keys of a map, or the elements of a set, if more than {@link #MAX_MIXED_KEYS} of them share one
     * hash code while Java cannot order them, because they are of different types or of a type without an order.
     * Keys that are all of one type with an order, such as texts, cost one pass and no hash codes.
     *
     * @param keys  the keys or elements, of one map or set or of the maps that go into one copy; must not be
     *              {@code null}
     * @param size  the number of the keys or elements
     * @param inSet whether the keys are the elements of a set, for the message
     * @throws IllegalArgumentException if more than {@link #MAX_MIXED_KEYS} keys that Java cannot order share a
     *                                  hash code
     */
    public static void checkMixedKeys(@NotNull final Iterable<?> keys, final long size, final boolean inSet) {
        if (size <= MAX_MIXED_KEYS || ofOneOrderedType(keys)) {
            return;
        }
        // For each hash code: the type of its first key, the number of its keys, and whether Java cannot order them
        final Map<Integer, Object[]> byHash = new java.util.HashMap<>();
        for (final Object key : keys) {
            final Class<?> type = key == null ? Void.class : key.getClass();
            final Object[] group = byHash.computeIfAbsent(java.util.Objects.hashCode(key),
                    hash -> new Object[] {type, 0, false});
            group[1] = (int) group[1] + 1;
            if (group[0] != type || key != null && !(key instanceof Comparable<?>)) {
                group[2] = true;
            }
            if ((boolean) group[2] && (int) group[1] > MAX_MIXED_KEYS) {
                throw new IllegalArgumentException(inSet
                        ? "A set has more than " + MAX_MIXED_KEYS
                        + " elements with the same hash code that Java cannot keep apart quickly"
                        : "A map has more than " + MAX_MIXED_KEYS
                        + " keys with the same hash code that Java cannot keep apart quickly");
            }
        }
    }

    /**
     * Tells whether all keys are of one type that Java can order, and none is {@code null}.
     */
    private static boolean ofOneOrderedType(@NotNull final Iterable<?> keys) {
        Class<?> type = null;
        for (final Object key : keys) {
            if (!(key instanceof Comparable<?>) || type != null && key.getClass() != type) {
                return false;
            }
            type = key.getClass();
        }
        return true;
    }

    /**
     * Returns the exception for a list or map that contains itself.
     *
     * @return the exception; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException containsItself() {
        return new IllegalArgumentException("A list or map contains itself");
    }

    /**
     * Returns the exception for a conversion into Gson or Jackson whose result would hold more values than
     * {@link #MAX_REPEATED_VALUES} and {@link #MAX_REPEAT_FACTOR} allow.
     *
     * @param values the values that the result would hold, or {@link Long#MAX_VALUE} if more
     * @param limit  the most values allowed for this input
     * @return the exception; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException repeatsTooMuch(final long values, final long limit) {
        return new IllegalArgumentException("Lists and maps that occur more than once would make "
                + (values == Long.MAX_VALUE ? "more than " + limit : String.valueOf(values))
                + " values; the limit is " + limit + ", the larger of " + MAX_REPEATED_VALUES + " and "
                + MAX_REPEAT_FACTOR + " times the distinct values");
    }

    /**
     * Returns the exception for keys of maps that would be written with too many characters.
     *
     * @return the exception; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException keyTextTooLong() {
        return new IllegalArgumentException("Keys of maps that are no texts would be written with more than "
                + MAX_KEY_TEXT + " characters");
    }

    /**
     * Estimates the characters that a value which is no list or map takes up in a key that is written as text,
     * with the separator after it.
     *
     * @param scalar the value; may be {@code null}
     * @return the estimated length
     */
    public static long keyTextLength(@Nullable final Object scalar) {
        final long length = scalar instanceof Number number ? textLength(number)
                : scalar instanceof CharSequence text ? text.length() : 5;
        return length + 2;
    }

    /**
     * Converts a value of one format into another format.
     *
     * <p>The kind of each value is found in this order: boolean, number, string, list, map. A value of none of these
     * kinds becomes {@link DynamicOps#empty()} of the target, except a {@link java.util.Set} of SnakeYAML, which
     * SnakeYAML makes of a {@code !!set}: converted from SnakeYAML into SnakeYAML, it becomes a set of the converted
     * elements, null elements included. A boolean is asked for first, so that 0 and 1 of a
     * format without booleans stay numbers. Entries of a map with a {@code null} key are left out, and a
     * {@code null} value of an entry becomes {@link DynamicOps#empty()}.</p>
     *
     * @param target the operations of the format to convert to; must not be {@code null}
     * @param source the operations of the format of the input; must not be {@code null}
     * @param input  the value to convert; must not be {@code null}
     * @param <T>    the type of the target format
     * @param <U>    the type of the source format
     * @return the converted value; never {@code null}
     * @throws NullPointerException     if an argument or an element of a list is {@code null}
     * @throws IllegalArgumentException if lists and maps are nested deeper than {@link #MAX_DEPTH} or one of them
     *                                  contains itself, or if keys that are no texts would be written with more than
     *                                  {@link #MAX_KEY_TEXT} characters
     */
    @NotNull
    public static <T, U> T convert(@NotNull final DynamicOps<T> target,
                                   @NotNull final DynamicOps<U> source,
                                   @NotNull final U input) {
        Preconditions.checkNotNull(target, "target must not be null");
        Preconditions.checkNotNull(source, "source must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        boolean share = false;
        if (sharesByParsing(source)) {
            if (SNAKE_YAML_OPS.equals(target.getClass().getName())) {
                // Each place gets its own result, as in 0.5.0, unless that would write the input out far beyond its size
                share = !Materialized.withinLimit(source, input);
            } else {
                Materialized.check(source, input);
            }
        }
        return new Conversion<>(target, source, share).run(input);
    }

    /**
     * The class of the SnakeYAML adapter, whose results may share a list or map; named as text, so that this class
     * does not load SnakeYAML when it is not on the class path.
     */
    private static final String SNAKE_YAML_OPS = "de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps";

    /**
     * The classes of the adapters whose parsers never put one array or object in several places: Gson and Jackson
     * build a new node for each place, and Jackson YAML does not resolve aliases. In their trees, only program code
     * shares a node, for example a fix that sets one default object in many entries. Named as text, so that this class
     * does not load a library that is not on the class path.
     */
    private static final java.util.Set<String> TREES_WITHOUT_ALIASES = java.util.Set.of(
            "de.splatgames.aether.datafixers.codec.json.gson.GsonOps",
            "de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps",
            "de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps",
            "de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps",
            "de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps",
            "de.splatgames.aether.datafixers.codec.gson.GsonOps",
            "de.splatgames.aether.datafixers.codec.jackson.JacksonOps");

    /**
     * Tells whether the parser of a format can put one list or map in several places, as the aliases of YAML do in
     * the data of SnakeYAML. Only for such a source, and for a source of unknown ops, does a conversion convert each
     * list or map once and refer to that one result at each of its places, see {@link Copies}. A shared array or
     * object of a Gson or Jackson tree is converted at each place, as in earlier releases.
     *
     * @param source the ops of the source
     * @return whether lists and maps are converted once each
     */
    static boolean sharesByParsing(@NotNull final DynamicOps<?> source) {
        return !TREES_WITHOUT_ALIASES.contains(source.getClass().getName());
    }

    /**
     * One conversion, with its open lists and maps.
     *
     * @param <T> the type of the target format
     * @param <U> the type of the source format
     */
    private static final class Conversion<T, U> {

        /**
         * The operations of the target format.
         */
        private final DynamicOps<T> target;

        /**
         * The operations of the source format.
         */
        private final DynamicOps<U> source;

        /**
         * The converted lists and maps of this conversion, found by identity, or {@code null} for a source whose
         * lists and maps occur in one place each, unless program code shares them, see {@link #sharesByParsing}.
         */
        @Nullable
        private final Copies copies;

        /**
         * The open lists and maps, the innermost one first.
         */
        private final Deque<Level<T, U>> open = new ArrayDeque<>();

        /**
         * The characters that keys of maps which are no texts take up as text so far, see {@link #countKeyText}.
         */
        private long keyText;

        /**
         * Whether a list or map that occurs more than once takes its one result at all places, as in SnakeYAML, rather
         * than a copy for each place, as a tree of Gson or Jackson needs.
         */
        private final boolean shareResults;

        /**
         * Whether a {@link java.util.Set}, which SnakeYAML makes of a {@code !!set}, is converted into a set: only
         * from SnakeYAML into SnakeYAML. For other formats, a set is none of the kinds of values that the conversion
         * knows.
         */
        private final boolean keepSets;



        /**
         * Creates a conversion.
         */
        Conversion(@NotNull final DynamicOps<T> target, @NotNull final DynamicOps<U> source, final boolean share) {
            this.target = target;
            this.source = source;
            this.shareResults = share;
            this.keepSets = SNAKE_YAML_OPS.equals(source.getClass().getName())
                    && SNAKE_YAML_OPS.equals(target.getClass().getName());
            // Without sharing, a list or map is converted at each place, and the walk finds one that contains itself
            this.copies = share || sharesByParsing(source) && !SNAKE_YAML_OPS.equals(target.getClass().getName())
                    ? new Copies() : null;
        }

        /**
         * Converts the input.
         *
         * @param input the value to convert
         * @return the converted value
         */
        @NotNull
        T run(@NotNull final U input) {
            final T leaf = start(input);
            if (leaf != null) {
                return leaf;
            }
            while (true) {
                final Level<T, U> level = this.open.peek();
                if (level.pendingValue != null) {
                    final U value = level.pendingValue;
                    level.pendingValue = null;
                    final T converted = start(value);
                    if (converted != null) {
                        level.accept(converted, this.target);
                    }
                    continue;
                }
                if (!level.children.hasNext()) {
                    this.open.pop();
                    final T result = level.finish(this.target);
                    if (level.copy != null) {
                        level.copy.close(result);
                    }
                    final Level<T, U> parent = this.open.peek();
                    if (parent == null) {
                        return result;
                    }
                    parent.accept(result, this.target);
                    continue;
                }
                final T converted;
                if (level.entries != null) {
                    @SuppressWarnings("unchecked")
                    final Pair<U, U> entry = (Pair<U, U>) level.children.next();
                    final U key = entry.first();
                    if (key == null) {
                        continue; // Entries with null keys are left out
                    }
                    level.value = entry.second();
                    level.awaitingKey = true;
                    converted = start(key);
                } else {
                    @SuppressWarnings("unchecked")
                    final U element = Preconditions.checkNotNull((U) level.children.next(), "input must not be null");
                    converted = start(element);
                }
                if (converted != null) {
                    level.accept(converted, this.target);
                }
            }
        }

        /**
         * Converts a value that is no list or map, or opens a list or map.
         *
         * @param value the value
         * @return the converted value, or {@code null} if a list or map was opened
         */
        @Nullable
        private T start(@NotNull final U value) {
            final DataResult<Boolean> bool = this.source.getBooleanValue(value);
            if (bool.isSuccess()) {
                countKeyText(Boolean.TRUE);
                return this.target.createBoolean(bool.result().orElseThrow());
            }
            final DataResult<Number> number = this.source.getNumberValue(value);
            if (number.isSuccess()) {
                final Number n = number.result().orElseThrow();
                countKeyText(n);
                return this.target.createNumeric(n);
            }
            final DataResult<String> string = this.source.getStringValue(value);
            if (string.isSuccess()) {
                final String text = string.result().orElseThrow();
                countKeyText(text);
                return this.target.createString(text);
            }
            final DataResult<Stream<U>> list = this.source.getList(value);
            if (list.isSuccess()) {
                return open(value, list.result().orElseThrow().iterator(), false, false);
            }
            final DataResult<Stream<Pair<U, U>>> map = this.source.getMapEntries(value);
            if (map.isSuccess()) {
                return open(value, map.result().orElseThrow().iterator(), true, false);
            }
            if (this.keepSets && value instanceof java.util.Set<?> set) {
                checkMixedKeys(set, set.size(), true);
                // A null element is null of SnakeYAML in the set, as wrap leaves sets as they are
                final U empty = this.source.empty();
                @SuppressWarnings("unchecked")
                final Iterator<U> elements = set.stream().map(element -> element != null ? (U) element : empty)
                        .iterator();
                return open(value, elements, false, true);
            }
            return this.target.empty();
        }

        /**
         * Opens a list or map, or returns its earlier result.
         *
         * <p>With a table of copies, a list or map of a source that can share them is converted once, and each further
         * place takes its one result or a copy of it, see {@link Copies}; without one, it is converted at each place. Inside a key of a map it is converted at each place instead, since the
         * target writes each key as text, and its brackets count against {@link #MAX_KEY_TEXT}.</p>
         *
         * @return the earlier result of the list or map, or {@code null} if it was opened
         */
        @Nullable
        @SuppressWarnings("unchecked")
        private T open(@NotNull final U value, @NotNull final Iterator<?> children, final boolean map,
                       final boolean set) {
            final Level<T, U> parent = this.open.peek();
            final int keyDepth = keyDepth(parent);
            Copies.Copy copy = null;
            if (this.copies == null) {
                checkDepth(this.open.size(), this.open);
                if (keyDepth > 0) {
                    addKeyText(2);
                }
            } else {
                checkDepth(this.open.size());
                if (keyDepth > 0) {
                    addKeyText(2);
                } else {
                    copy = this.copies.open(value, null);
                    if (!copy.isOpen()) {
                        return again(copy);
                    }
                }
            }
            this.open.push(new Level<>(value, children, map, set, copy, keyDepth));
            return null;
        }

        /**
         * Returns the result of a list or map that was converted before: the same result if the target shares it, else
         * a copy of its own for this place, as a tree of Gson or Jackson shares no node. {@link #convert} counted the
         * values of these copies before.
         */
        @NotNull
        @SuppressWarnings("unchecked")
        private T again(@NotNull final Copies.Copy copy) {
            final T earlier = (T) copy.target();
            if (this.shareResults) {
                return earlier;
            }
            return this.target.convertTo(this.target, earlier);
        }

        /**
         * Adds characters to the text of the keys of this conversion.
         *
         * @throws IllegalArgumentException if the keys would be longer than {@link #MAX_KEY_TEXT}
         */
        private void addKeyText(final long length) {
            this.keyText += length;
            if (this.keyText > MAX_KEY_TEXT) {
                throw keyTextTooLong();
            }
        }

        /**
         * Counts the text that a value which is no list or map adds to keys of maps that are no texts.
         *
         * <p>A target format writes such a key as text when it builds the map, once for each place: for every list or
         * map that is a key, and for every key that is a long number. A value of SnakeYAML that an alias puts into
         * many keys is therefore turned into text once per key, so this text is counted against
         * {@link #MAX_KEY_TEXT}. A text that is itself a key is used as it is and not counted, and neither are values
         * outside of keys, which the target shares instead of writing them out.</p>
         *
         * @param scalar the value: a {@link Boolean}, {@link Number} or {@link String}
         * @throws IllegalArgumentException if the keys of this conversion would be longer than {@link #MAX_KEY_TEXT}
         */
        private void countKeyText(@NotNull final Object scalar) {
            final Level<T, U> parent = this.open.peek();
            if (parent == null || parent.keyDepth == 0 && !(parent.awaitingKey && scalar instanceof Number)) {
                return;
            }
            final long length = keyTextLength(scalar);
            if (parent.keyDepth == 0 && length < MIN_COUNTED_KEY_LENGTH + 2) {
                return; // A short number as a key
            }
            addKeyText(length);
        }

        /**
         * Counts the levels of a key of a map that a new list or map below a level lies in.
         *
         * @param parent the level around the new list or map; {@code null} for the outermost one
         * @return the number of levels of the key, the new one included; 0 outside of a key
         * @throws IllegalArgumentException if there are more than {@link #MAX_KEY_DEPTH} of them
         */
        private static int keyDepth(@Nullable final Level<?, ?> parent) {
            if (parent == null) {
                return 0;
            }
            final int keyDepth = parent.keyDepth > 0 ? parent.keyDepth + 1 : parent.awaitingKey ? 1 : 0;
            checkKeyDepth(keyDepth);
            return keyDepth;
        }
    }

    /**
     * A list or map whose children are being converted.
     *
     * @param <T> the type of the target format
     * @param <U> the type of the source format
     */
    private static final class Level<T, U> implements Copies.Open {

        /**
         * The list or map in the source format.
         */
        final U input;

        /**
         * The elements, or the entries, that are left.
         */
        final Iterator<?> children;

        /**
         * The entry of the list or map in the table of converted lists and maps; {@code null} if it has none.
         */
        @Nullable
        final Copies.Copy copy;

        /**
         * The number of levels of a key of a map that this list or map lies in, itself included; 0 outside of a key.
         */
        final int keyDepth;

        /**
         * The converted elements of a list; {@code null} for a map.
         */
        final List<T> elements;

        /**
         * The converted entries of a map; {@code null} for a list.
         */
        final List<Pair<T, T>> entries;

        /**
         * Whether the result is a set of SnakeYAML rather than a list.
         */
        final boolean set;

        /**
         * The value of the current entry, while its key is converted; may be {@code null}.
         */
        U value;

        /**
         * The value of the current entry, once its key is converted; {@code null} otherwise.
         */
        U pendingValue;

        /**
         * The converted key of the current entry.
         */
        T key;

        /**
         * Whether the next converted value is the key of the current entry.
         */
        boolean awaitingKey;

        /**
         * Opens a list or map.
         */
        Level(@NotNull final U input, @NotNull final Iterator<?> children, final boolean map, final boolean set,
              @Nullable final Copies.Copy copy, final int keyDepth) {
            this.input = input;
            this.children = children;
            this.copy = copy;
            this.keyDepth = keyDepth;
            this.elements = map ? null : new ArrayList<>();
            this.entries = map ? new ArrayList<>() : null;
            this.set = set;
        }

        @NotNull
        @Override
        public Object source() {
            return this.input;
        }

        /**
         * Takes a converted child: an element, the key of the current entry, or its value.
         */
        void accept(@NotNull final T converted, @NotNull final DynamicOps<T> target) {
            if (this.elements != null) {
                this.elements.add(converted);
            } else if (this.awaitingKey) {
                this.awaitingKey = false;
                if (this.value == null) {
                    this.entries.add(Pair.of(converted, target.empty()));
                } else {
                    this.key = converted;
                    this.pendingValue = this.value;
                }
                this.value = null;
            } else {
                this.entries.add(Pair.of(this.key, converted));
                this.key = null;
            }
        }

        /**
         * Builds the converted list or map.
         */
        @NotNull
        @SuppressWarnings("unchecked")
        T finish(@NotNull final DynamicOps<T> target) {
            if (this.set) {
                // Only for SnakeYAML, whose values are Objects; null of SnakeYAML becomes null in the set again
                final T empty = target.empty();
                final java.util.Set<Object> result = new java.util.LinkedHashSet<>();
                for (final T element : this.elements) {
                    result.add(element == empty ? null : element);
                }
                return (T) result;
            }
            return this.elements != null ? target.createList(this.elements.stream())
                    : target.createMap(this.entries.stream());
        }
    }
}
