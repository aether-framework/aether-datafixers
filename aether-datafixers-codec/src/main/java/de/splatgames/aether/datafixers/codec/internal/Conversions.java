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
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The parts of a conversion between two formats that do not depend on the target format.
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are stateless and can be called from any thread.</p>
 *
 * @author Erik Pförtner
 * @see DynamicOps#convertTo(DynamicOps, Object)
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class Conversions {

    /**
     * The deepest nesting of lists and maps that a conversion follows. The adapters publish it as their
     * {@code MAX_DEPTH}.
     *
     * <p>It is the depth that Jackson's parsers accept by default, so that every document that Jackson reads can be
     * migrated. All walks over data keep their own stack, so the limit does not depend on the stack of the thread.</p>
     */
    public static final int MAX_DEPTH = 1_000;

    /**
     * The values that a conversion into a tree of Gson or Jackson may always make again for lists, maps and sets that
     * occur more than once in its input. {@code SnakeYamlOps} publishes it as its {@code MAX_REPEATED_VALUES}.
     *
     * <p>Such a conversion copies a list or map once for each place, because a tree of Gson or Jackson is changed in
     * place by the programs that use it. The values made again may be at most this number, or
     * {@link #MAX_REPEAT_FACTOR} times the values that occur once in the input if that is more. Each element of a list
     * counts as a value, an empty list or map included, and so does each entry of a map, with its key. A
     * conversion from SnakeYAML counts before it builds anything, so that it refuses such an input before the tree
     * grows. Copies of SnakeYAML and
     * conversions into SnakeYAML have no such limit, as they put one copy into all places of a list or map.</p>
     */
    public static final int MAX_REPEATED_VALUES = 10_000_000;

    /**
     * How many times as many values as occur once in its input a conversion into a tree of Gson or Jackson may make
     * again for lists, maps and sets that occur more than once, when that is more than {@link #MAX_REPEATED_VALUES}.
     * {@code SnakeYamlOps} publishes it as its {@code MAX_REPEAT_FACTOR}.
     */
    public static final int MAX_REPEAT_FACTOR = 4;

    /**
     * The values that the count before a conversion from SnakeYAML walks without telling lists and maps apart; an
     * input with fewer values cannot reach {@link #MAX_REPEATED_VALUES}.
     */
    private static final int UNCOUNTED_VALUES = 10_000;

    /**
     * The distinct lists, maps and sets that the count before a codec reads SnakeYAML data first remembers by
     * identity. Data with fewer of them, such as a tree that aliases share, is counted at once, however many places
     * they take.
     */
    private static final int FEW_COLLECTIONS = 4_096;

    /**
     * The result of a count by identity that met more than its most distinct lists, maps and sets; compared by
     * identity.
     */
    private static final long[] MANY_COLLECTIONS = new long[0];

    /**
     * The most characters of text that a copy or conversion makes for the keys of maps that are no text, such as a
     * key that is a list, a map or a set. {@code SnakeYamlOps} publishes it as its {@code MAX_KEY_TEXT}.
     *
     * <p>Such a text is made anew at every place of the key: a YAML key that is a list of aliases has a short YAML
     * text and a long text as key, and an alias can put one such key into many maps. The limit counts all key texts
     * of one walk that are made from a list, map or set or from a value of an unknown class.</p>
     */
    public static final int MAX_KEY_TEXT = 10_000_000;

    /**
     * The shortest text of a value, in characters, whose result a walk remembers, so that all places of the value
     * share one result.
     *
     * <p>A conversion can make something new of a value, such as the Base64 text of binary data. A shorter value
     * makes at most this many characters at each of its places, and each place is a value of the input. Not keeping
     * track of such values saves the memory of a table entry for each of them, as data has many short values.</p>
     */
    public static final int MIN_SHARED_TEXT = 64;

    /**
     * The largest number of bits, without the sign, that fit into an {@code int}.
     */
    private static final int INT_BITS = Integer.SIZE - 1;

    /**
     * The largest number of bits, without the sign, that fit into a {@code long}.
     */
    private static final int LONG_BITS = Long.SIZE - 1;

    /**
     * The text of a number with an exponent.
     */
    private static final Pattern EXPONENT = Pattern.compile("[-+]?\\d+(\\.\\d+)?[eE][-+]?\\d+");

    /**
     * Jackson's node for "no content". The class is named and not used, because Jackson is optional.
     */
    private static final String JACKSON_MISSING_NODE = "com.fasterxml.jackson.databind.node.MissingNode";

    /**
     * Private constructor, this class has only static methods.
     */
    private Conversions() {
        // Static methods only
    }

    /**
     * Returns the number as one of the standard classes of Java, without changing its value.
     *
     * <p>A standard number comes back as it is. A number of any other class, such as the one that
     * Gson uses for parsed JSON, is read from its text:</p>
     * <ul>
     *   <li>Text without {@code .}, {@code e} and {@code E} becomes the first of {@link Integer},
     *       {@link Long} and {@link BigInteger} that fits</li>
     *   <li>Other text becomes a {@link Double} if that keeps the decimal value, otherwise a
     *       {@link BigDecimal}. An exponent is never expanded</li>
     *   <li>Text that is no decimal number, such as {@code NaN}, becomes the
     *       {@link Number#doubleValue()}</li>
     * </ul>
     *
     * @param value the number; must not be {@code null}
     * @return a {@link Byte}, {@link Short}, {@link Integer}, {@link Long}, {@link Float}, {@link Double},
     *         {@link BigInteger} or {@link BigDecimal} with the same value; never {@code null}
     * @throws NumberFormatException if the exponent is outside the range of {@link BigDecimal}
     */
    @NotNull
    public static Number standardNumber(@NotNull final Number value) {
        Preconditions.checkNotNull(value, "value must not be null");
        if (value instanceof Integer || value instanceof Long || value instanceof Double
                || value instanceof Float || value instanceof Short || value instanceof Byte
                || value instanceof BigInteger || value instanceof BigDecimal) {
            return value;
        }
        final String text = value.toString();
        try {
            return isInteger(text) ? smallestInteger(new BigInteger(text)) : decimal(text);
        } catch (final NumberFormatException e) {
            if (EXPONENT.matcher(text).matches()) {
                throw e; // An exponent that BigDecimal cannot hold: a double would be 0 or infinite
            }
            return value.doubleValue();
        }
    }

    /**
     * Checks whether the text of a number is the one of an integer.
     *
     * @param text the text of the number
     * @return {@code true} if the text has neither a decimal point nor an exponent
     */
    private static boolean isInteger(@NotNull final String text) {
        return text.indexOf('.') < 0 && text.indexOf('e') < 0 && text.indexOf('E') < 0;
    }

    /**
     * Returns an integer in the smallest class that holds it, starting with {@link Integer}.
     *
     * @param value the integer
     * @return the same value as {@link Integer}, {@link Long} or {@link BigInteger}
     */
    @NotNull
    private static Number smallestInteger(@NotNull final BigInteger value) {
        if (value.bitLength() <= INT_BITS) {
            return value.intValue();
        }
        if (value.bitLength() <= LONG_BITS) {
            return value.longValue();
        }
        return value;
    }

    /**
     * Reads a decimal number.
     *
     * @param text the text of the number
     * @return a {@link Double} if its shortest text has the same decimal value, otherwise a {@link BigDecimal}
     * @throws NumberFormatException if the text is no decimal number
     */
    @NotNull
    private static Number decimal(@NotNull final String text) {
        final BigDecimal exact = new BigDecimal(text);
        final double rounded = exact.doubleValue();
        if (Double.isInfinite(rounded) || new BigDecimal(Double.toString(rounded)).compareTo(exact) != 0) {
            return exact;
        }
        return Double.parseDouble(text);
    }

    /**
     * Checks whether a value is the null of its format.
     *
     * <p>The missing node, which Jackson returns for a file without content, counts as null.</p>
     *
     * @param ops   the operations of the value's format; must not be {@code null}
     * @param value the value; must not be {@code null}
     * @param <U>   the type of the value
     * @return {@code true} if the value stands for null
     */
    public static <U> boolean isNull(@NotNull final DynamicOps<U> ops,
                                     @NotNull final U value) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        return ops.empty().equals(value) || JACKSON_MISSING_NODE.equals(value.getClass().getName());
    }

    /**
     * Converts a value of one format into another, at most {@link #MAX_DEPTH} lists and maps deep.
     *
     * <p>The kind of the value is found in this order: boolean, number, string, list, map, and the null of the
     * source format. The values below a list or map are converted the same way, and the results are handed to
     * {@link DynamicOps#createList(Stream)} and {@link DynamicOps#createMap(Stream)} of the target. Map entries with a
     * {@code null} key are left out, and a {@code null} value becomes {@link DynamicOps#empty()} of the target.</p>
     *
     * <p>Lists and maps are told apart by identity. One that occurs in several places of an input that is no tree of
     * Gson or Jackson, such as a YAML alias that SnakeYAML loaded as a second reference or one default map that a fix
     * put into many entries, is converted once. Into SnakeYAML, this one result takes all its places, as the list or
     * map did in the input. Into any other format, each further place gets a copy of the result, made with the
     * target's {@link DynamicOps#convertTo(DynamicOps, Object)}; the values copied in this way may be at most
     * {@link #MAX_REPEATED_VALUES}, or {@link #MAX_REPEAT_FACTOR} times the values that occur once if that is more. An
     * input of SnakeYAML is counted before anything is built. A
     * tree of Gson or Jackson is converted once per place without this count: their parsers never share a node. A list
     * or map that contains itself is refused. A text, number or binary value of at least {@link #MIN_SHARED_TEXT}
     * characters that occurs in several places is converted once, and all its places share the result.</p>
     *
     * @param source the operations of the input's format; must not be {@code null}
     * @param input  the value; must not be {@code null}
     * @param target the operations of the result's format; must not be {@code null}
     * @param <U>    the type of the input
     * @param <T>    the type of the result
     * @return the converted value; never {@code null}
     * @throws IllegalArgumentException if a value has no counterpart in the target format, if lists and maps are
     *                                  nested deeper than {@link #MAX_DEPTH}, if one of them contains itself, or if
     *                                  the ones that occur more than once would be copied to more values than
     *                                  {@link #MAX_REPEATED_VALUES} and {@link #MAX_REPEAT_FACTOR} allow
     */
    @NotNull
    public static <U, T> T convert(@NotNull final DynamicOps<U> source,
                                   @NotNull final U input,
                                   @NotNull final DynamicOps<T> target) {
        Preconditions.checkNotNull(source, "source must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(target, "target must not be null");
        if (isTree(source)) {
            return Repeats.runTree(repeats -> walk(source, input, target, repeats, false, true));
        }
        final boolean share = target instanceof SnakeYamlOps;
        final boolean counted = !share && source instanceof SnakeYamlOps;
        if (counted) {
            checkRepeats(input);
        }
        return Repeats.run(repeats -> walk(source, input, target, repeats, share, counted));
    }

    /**
     * Tells whether the operations work on trees of Gson or Jackson. Their parsers never put one node in several
     * places; a shared node comes from the code of a program, such as a fix that writes one default object into
     * every entry, and is converted once per place without a limit.
     *
     * @param ops the operations of the input's format
     * @return {@code true} for the adapters of Gson and Jackson
     */
    private static boolean isTree(@NotNull final DynamicOps<?> ops) {
        return ops instanceof GsonOps || ops instanceof JacksonJsonOps || ops instanceof JacksonYamlOps
                || ops instanceof JacksonTomlOps || ops instanceof JacksonXmlOps;
    }

    /**
     * Converts a value in one walk, without recursion: the lists and maps that are being converted wait on a stack of
     * their own, so that the walk needs the same small part of the Java stack for every depth.
     *
     * @param source  the format of the input
     * @param input   the value
     * @param target  the format of the result
     * @param repeats the limits of this walk
     * @param share   whether a list or map that is reached again takes the same result in all its places, rather
     *                than a copy of it
     * @param counted whether the copies for further places were counted before the walk
     * @param <U>     the type of the input
     * @param <T>     the type of the result
     * @return the converted value
     */
    @NotNull
    private static <U, T> T walk(@NotNull final DynamicOps<U> source,
                                 @NotNull final U input,
                                 @NotNull final DynamicOps<T> target,
                                 @NotNull final Repeats repeats,
                                 final boolean share,
                                 final boolean counted) {
        final Deque<Level<U, T>> open = new ArrayDeque<>();
        final Done<T> done = new Done<>();
        T result = start(source, input, target, repeats, open, share, counted, done);
        while (!open.isEmpty()) {
            final Level<U, T> level = open.peek();
            if (result != null) {
                level.accept(result, done);
                result = null;
            }
            final U next;
            if (level.awaitsValue()) {
                next = level.value();
                if (next == null) {
                    result = target.empty();
                    done.leaf();
                    continue;
                }
            } else if (level.children.hasNext()) {
                if (level.map) {
                    @SuppressWarnings("unchecked")
                    final Pair<U, U> entry = (Pair<U, U>) level.children.next();
                    if (entry.first() == null) {
                        continue; // An entry without a key has no counterpart
                    }
                    repeats.count(); // The entry, as in Level.accept
                    level.expect(entry.second());
                    next = entry.first();
                } else {
                    @SuppressWarnings("unchecked")
                    final U element = (U) level.children.next();
                    repeats.count();
                    if (element == null) {
                        result = target.empty();
                        done.leaf();
                        continue;
                    }
                    next = element;
                }
            } else {
                open.pop();
                repeats.leave();
                result = level.build(target);
                repeats.finish(level.made, result, level.levels + 1, level.values);
                done.set(level.levels + 1, level.values);
                if (open.isEmpty()) {
                    return result;
                }
                continue;
            }
            result = start(source, next, target, repeats, open, share, counted, done);
        }
        return Preconditions.checkNotNull(result);
    }

    /**
     * Converts a value that is no list or map, or opens a list or map on top of the stack.
     *
     * <p>A list or map that was converted before takes its earlier result, or a copy of it if {@code share} is
     * {@code false}; {@code done} learns the levels and values of what it returns.</p>
     *
     * @return the converted value, or {@code null} if a list or map was opened
     */
    @Nullable
    private static <U, T> T start(@NotNull final DynamicOps<U> source,
                                  @NotNull final U input,
                                  @NotNull final DynamicOps<T> target,
                                  @NotNull final Repeats repeats,
                                  @NotNull final Deque<Level<U, T>> open,
                                  final boolean share,
                                  final boolean counted,
                                  @NotNull final Done<T> done) {
        done.leaf();
        final Object earlier = repeats.earlier(input, open.size());
        if (earlier instanceof Repeats.Made made) {
            done.set(made.levels(), made.values());
            @SuppressWarnings("unchecked")
            final T result = (T) made.result();
            if (share) {
                return result;
            }
            if (!counted) {
                repeats.countAgain(made.values());
            }
            return target.convertTo(target, result);
        }
        if (earlier != null) {
            @SuppressWarnings("unchecked")
            final T result = (T) earlier;
            return result;
        }
        // Boolean first, so that 0 and 1 of a format without booleans stay numbers
        final DataResult<Boolean> bool = source.getBooleanValue(input);
        if (bool.isSuccess()) {
            return target.createBoolean(bool.result().orElseThrow());
        }
        final DataResult<Number> number = source.getNumberValue(input);
        if (number.isSuccess()) {
            final Number value = number.result().orElseThrow();
            return leaf(repeats, input, value, Repeats.textLength(value), target::createNumeric);
        }
        final DataResult<String> string = source.getStringValue(input);
        if (string.isSuccess()) {
            final String text = string.result().orElseThrow();
            return leaf(repeats, input, text, text.length(), target::createString);
        }
        final DataResult<Stream<U>> list = source.getList(input);
        if (list.isSuccess()) {
            repeats.checkDepth(open.size());
            open.push(new Level<>(repeats.enter(input), false, list.result().orElseThrow().iterator()));
            return null;
        }
        final DataResult<Stream<Pair<U, U>>> map = source.getMapEntries(input);
        if (map.isSuccess()) {
            repeats.checkDepth(open.size());
            open.push(new Level<>(repeats.enter(input), true, map.result().orElseThrow().iterator()));
            return null;
        }
        if (isNull(source, input)) {
            return target.empty();
        }
        throw unsupported(source, input);
    }

    /**
     * Converts a number or text, once for all its places if its text is long.
     *
     * <p>A value with a text of at least {@link #MIN_SHARED_TEXT} characters is remembered under the node of the
     * input and under the number or text inside it, because some formats make a new node at every visit, such as
     * Gson for keys, but keep the text inside. Its later places share the result.</p>
     *
     * @param repeats the limits of the walk
     * @param input   the node of the input, which {@link #start} did not find before
     * @param inner   the number or text inside it
     * @param length  the length of its text, or -1 if it is unknown
     * @param convert the conversion of the inner value
     * @param <V>     the type of the inner value
     * @param <T>     the type of the result
     * @return the converted value
     */
    @NotNull
    private static <V, T> T leaf(@NotNull final Repeats repeats,
                                 @NotNull final Object input,
                                 @NotNull final V inner,
                                 final int length,
                                 @NotNull final Function<V, T> convert) {
        if (length < MIN_SHARED_TEXT) {
            return convert.apply(inner);
        }
        if (inner != input) {
            @SuppressWarnings("unchecked")
            final T earlier = (T) repeats.earlier(inner, 0);
            if (earlier != null) {
                return earlier;
            }
        }
        final T converted = convert.apply(inner);
        repeats.remember(input, inner, converted);
        return converted;
    }

    /**
     * A list or map whose values are being converted.
     *
     * @param <U> the type of the input
     * @param <T> the type of the result
     */
    private static final class Level<U, T> {

        /**
         * The record of its result, see {@link Repeats#enter(Object)}, or {@code null} in a walk of a tree.
         */
        @Nullable
        private final Repeats.Made made;

        /**
         * The most levels of lists and maps of a converted value.
         */
        private int levels;

        /**
         * The values below it so far, counted once per place.
         */
        private long values;

        /**
         * Whether it is a map.
         */
        private final boolean map;

        /**
         * The elements or entries that are left.
         */
        @NotNull
        private final Iterator<?> children;

        /**
         * The converted elements, or the converted keys and values by turns.
         */
        private final List<T> converted = new ArrayList<>();

        /**
         * The value of the current entry of a map, whose key is being converted or was converted.
         */
        @Nullable
        private U value;

        /**
         * Whether the key of the current entry was converted and its value is next.
         */
        private boolean keyDone;

        /**
         * Whether an entry is being converted.
         */
        private boolean inEntry;

        Level(@Nullable final Repeats.Made made, final boolean map, @NotNull final Iterator<?> children) {
            this.made = made;
            this.map = map;
            this.children = children;
        }

        /**
         * Starts an entry of a map, whose key is converted next.
         */
        void expect(@Nullable final U entryValue) {
            this.value = entryValue;
            this.inEntry = true;
            this.keyDone = false;
        }

        /**
         * Tells whether the value of the current entry is next.
         */
        boolean awaitsValue() {
            return this.inEntry && this.keyDone;
        }

        /**
         * Returns the value of the current entry.
         */
        @Nullable
        U value() {
            return this.value;
        }

        /**
         * Takes a converted element, key or value.
         */
        void accept(@NotNull final T result, @NotNull final Done<T> done) {
            this.converted.add(result);
            this.levels = Math.max(this.levels, done.levels);
            if (!this.map || this.keyDone) {
                // An entry of a map counts once, with its value, as in Repeats.count()
                this.values += 1 + done.values;
            }
            if (this.map) {
                if (this.keyDone) {
                    this.inEntry = false;
                    this.keyDone = false;
                    this.value = null;
                } else {
                    this.keyDone = true;
                }
            }
        }

        /**
         * Creates the converted list or map.
         */
        @NotNull
        T build(@NotNull final DynamicOps<T> target) {
            if (!this.map) {
                return target.createList(this.converted.stream());
            }
            final List<Pair<T, T>> entries = new ArrayList<>(this.converted.size() / 2);
            for (int i = 0; i < this.converted.size(); i += 2) {
                entries.add(Pair.of(this.converted.get(i), this.converted.get(i + 1)));
            }
            return target.createMap(entries.stream());
        }
    }

    /**
     * Checks that a list or map may be followed at a depth.
     *
     * @param depth the number of lists and maps around it
     * @throws IllegalArgumentException if there are already {@link #MAX_DEPTH} of them
     */
    public static void checkDepth(final int depth) {
        if (depth >= MAX_DEPTH) {
            throw tooDeep();
        }
    }

    /**
     * The levels of lists and maps and the values below the value that the walk converted last.
     *
     * @param <T> the type of the result
     */
    private static final class Done<T> {

        /** The levels of lists and maps of the value, 0 for a value that is no list or map. */
        private int levels;

        /** The values below the value, counted once per place. */
        private long values;

        /**
         * Notes a value that is no list or map.
         */
        void leaf() {
            this.levels = 0;
            this.values = 0;
        }

        /**
         * Notes a list or map.
         *
         * @param levels its levels of lists and maps
         * @param values the values below it
         */
        void set(final int levels, final long values) {
            this.levels = levels;
            this.values = values;
        }
    }

    /**
     * Creates the exception for lists and maps that are nested deeper than {@link #MAX_DEPTH}.
     *
     * @return the exception to throw; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException tooDeep() {
        return new IllegalArgumentException("Lists and maps are nested deeper than " + MAX_DEPTH + " levels");
    }

    /**
     * Creates the exception for a list, map or set that contains itself.
     *
     * @return the exception to throw; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException containsItself() {
        return new IllegalArgumentException("A list, map or set contains itself");
    }

    /**
     * Returns the exception for keys of maps that are no text and whose texts have more than
     * {@link #MAX_KEY_TEXT} characters.
     *
     * @return the exception, never {@code null}
     */
    @NotNull
    public static IllegalArgumentException keyTextTooLong() {
        return new IllegalArgumentException("Map keys that are no text make more than " + MAX_KEY_TEXT
                + " characters of text");
    }

    /**
     * Tells whether values made again for lists and maps in further places stay within {@link #MAX_REPEATED_VALUES}
     * and {@link #MAX_REPEAT_FACTOR}.
     *
     * @param again    the values made again
     * @param distinct the values that occur once
     * @return {@code true} if they stay within the limits
     */
    static boolean repeatsAllowed(final long again, final long distinct) {
        return again <= Math.max(MAX_REPEATED_VALUES, (double) MAX_REPEAT_FACTOR * distinct);
    }

    /**
     * Creates the exception for collections that occur more than once and would make too many values again. The
     * message names the limit that applies.
     *
     * @param distinct the values that occur once in the input
     * @return the exception to throw; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException repeatsTooMuch(final long distinct) {
        if ((double) MAX_REPEAT_FACTOR * distinct <= MAX_REPEATED_VALUES) {
            return new IllegalArgumentException("Lists, maps or sets that occur more than once would make more than "
                    + MAX_REPEATED_VALUES + " values again");
        }
        return new IllegalArgumentException("Lists, maps or sets that occur more than once would make more than "
                + MAX_REPEAT_FACTOR + " times as many values again as the " + distinct + " values that occur once");
    }

    /**
     * Counts, before a conversion of SnakeYAML data into a format whose trees are not shared, the values that the
     * conversion would make again for lists, maps and sets in further places, and refuses the input if they exceed
     * the limits. Each list, map and set is counted once and remembered by identity; the count of a further place is
     * the remembered number. First the data is walked without remembering anything, up to
     * {@code UNCOUNTED_VALUES} values: so few values cannot exceed the limits, and most data ends there.
     *
     * <p>A list or map that contains itself, or data deeper than {@link #MAX_DEPTH}, ends the count without a result;
     * the conversion refuses it with its own message. An entry of a map counts as one value with its key, as in the
     * conversion: a key that is a list or map becomes a text, which {@link #MAX_KEY_TEXT} limits.</p>
     *
     * @param input the data of SnakeYAML
     * @throws IllegalArgumentException if the values made again would exceed the limits
     */
    static void checkRepeats(@NotNull final Object input) {
        final long[] counts = repeatCounts(input, false);
        if (counts != null && !repeatsAllowed(counts[0], counts[1])) {
            throw repeatsTooMuch(counts[1]);
        }
    }

    /**
     * Tells whether SnakeYAML data could be copied with a copy of its own for each place of a list, map or set that
     * occurs more than once, within {@link #MAX_REPEATED_VALUES} and {@link #MAX_REPEAT_FACTOR}. The values are
     * counted as {@link #checkRepeats(Object)} counts them, before anything is copied.
     *
     * @param input the data of SnakeYAML; may be {@code null}
     * @return {@code true} if the values made again stay within the limits; {@code false} if they would not, if
     *         the data holds a list or map that contains itself or is deeper than {@link #MAX_DEPTH}, which a copy
     *         that keeps the sharing refuses with its own message, or if a key of a map is a list, map or set, whose
     *         text the copy limits only after it has copied it
     */
    public static boolean repeatsWithinLimits(@Nullable final Object input) {
        final long[] counts = repeatCounts(input, true);
        return counts != null && repeatsAllowed(counts[0], counts[1]);
    }

    /**
     * Counts, before a codec reads SnakeYAML data, the values that it would read again for lists, maps and sets in
     * further places, and tells why it must not read them. A codec builds a value for each place it reads, as a
     * conversion into Gson or Jackson makes a copy for each place, so the count is that of
     * {@link #checkRepeats(Object)} and the same limits apply. Data that such a conversion refuses before it counts,
     * a list, map or set that contains itself or lists and maps deeper than {@link #MAX_DEPTH}, is refused with the
     * message of the conversion.
     *
     * @param input the data of SnakeYAML; must not be {@code null}
     * @return the message of {@link #repeatsTooMuch(long)}, {@link #containsItself()} or {@link #tooDeep()} if a
     *         codec must not read the input, or {@code null}
     */
    @Nullable
    public static String readRefusal(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        try {
            // Data with few distinct lists and maps, such as a tree that aliases share, is counted by identity at
            // once. For other data, fewer values at all places than MAX_REPEATED_VALUES cannot exceed it, and a walk
            // that tells no lists and maps apart costs little beside the read, so the count by identity of all
            // lists and maps starts only beyond it
            long[] counts = repeatCounts(input, false, true, 0, FEW_COLLECTIONS);
            if (counts == MANY_COLLECTIONS) {
                counts = repeatCounts(input, false, true, MAX_REPEATED_VALUES, Integer.MAX_VALUE);
            }
            if (counts != null && !repeatsAllowed(counts[0], counts[1])) {
                return repeatsTooMuch(counts[1]).getMessage();
            }
        } catch (final IllegalArgumentException e) {
            return e.getMessage();
        }
        return null;
    }

    /**
     * Counts the values that a walk of SnakeYAML data would make again for lists, maps and sets in further places,
     * see {@link #checkRepeats(Object)}.
     *
     * @param input            the data of SnakeYAML; may be {@code null}
     * @param noCollectionKeys whether a key of a map that is a list, map or set ends the count without a result
     * @return the values made again and the values that occur once, both 0 for small data; or {@code null} if the
     *         data holds a list or map that contains itself or is deeper than {@link #MAX_DEPTH}, or a key that is a
     *         list, map or set while {@code noCollectionKeys} is set
     */
    @Nullable
    private static long[] repeatCounts(@Nullable final Object input, final boolean noCollectionKeys) {
        return repeatCounts(input, noCollectionKeys, false, UNCOUNTED_VALUES, Integer.MAX_VALUE);
    }

    /**
     * Counts the values that a walk of SnakeYAML data would make again, see {@link #repeatCounts(Object, boolean)}.
     *
     * @param input            the data of SnakeYAML; may be {@code null}
     * @param noCollectionKeys whether a key of a map that is a list, map or set ends the count without a result
     * @param refuse           whether a list or map that contains itself, or data deeper than {@link #MAX_DEPTH},
     *                         throws the exception of the conversion instead of ending the count without a result
     * @param uncounted        the values that the count first walks without telling lists and maps apart; data with
     *                         fewer values at all places returns 0 for both counts
     * @param maxCollections   the most distinct lists, maps and sets that the count by identity remembers; beyond
     *                         them it returns {@link #MANY_COLLECTIONS}
     * @return the counts as {@link #repeatCounts(Object, boolean)} returns them, or {@link #MANY_COLLECTIONS}
     * @throws IllegalArgumentException if {@code refuse} is set and the data contains itself or is too deep
     */
    @Nullable
    private static long[] repeatCounts(@Nullable final Object input, final boolean noCollectionKeys,
                                       final boolean refuse, final int uncounted, final int maxCollections) {
        if (input == null || !isJavaCollection(input) || countsBelow(input, uncounted, noCollectionKeys)) {
            return new long[] {0, 0};
        }
        final java.util.Map<Object, Long> placed = new java.util.IdentityHashMap<>();
        final Deque<Object[]> open = new ArrayDeque<>();
        open.push(new Object[] {input, javaChildren(input), 0L});
        placed.put(input, -1L);
        long distinct = 0;
        long done = -1;
        while (!open.isEmpty()) {
            final Object[] level = open.peek();
            long values = (long) level[2];
            if (done >= 0) {
                values = saturatedAdd(values, done);
                done = -1;
            }
            final Iterator<?> children = (Iterator<?>) level[1];
            if (!children.hasNext()) {
                open.pop();
                placed.put(level[0], values);
                done = values;
                continue;
            }
            Object child = children.next();
            if (child instanceof java.util.Map.Entry<?, ?> entry) {
                if (noCollectionKeys && isJavaCollection(entry.getKey())) {
                    return null;
                }
                child = entry.getValue(); // The entry counts as one value, its key with it
            }
            distinct++;
            values = saturatedAdd(values, 1);
            level[2] = values;
            if (isJavaCollection(child)) {
                final Long known = placed.get(child);
                if (known == null) {
                    if (open.size() >= MAX_DEPTH) {
                        if (refuse) {
                            throw tooDeep();
                        }
                        return null; // The conversion refuses it
                    }
                    if (placed.size() >= maxCollections) {
                        return MANY_COLLECTIONS;
                    }
                    placed.put(child, -1L);
                    open.push(new Object[] {child, javaChildren(child), 0L});
                } else if (known < 0) {
                    if (refuse) {
                        throw containsItself();
                    }
                    return null; // Contains itself: the conversion refuses it
                } else {
                    done = known;
                }
            }
        }
        final long all = done;
        return new long[] {all - distinct, distinct};
    }

    /**
     * Tells whether a walk of the data that follows every place meets fewer than the given number of values. The
     * walk ends at that number, or at {@link #MAX_DEPTH} levels.
     *
     * @param input            the data of SnakeYAML, a list, map, set or array
     * @param limit            the number of values
     * @param noCollectionKeys whether a key of a map that is a list, map or set ends the walk with {@code false}
     * @return {@code true} if the data has fewer values at all its places and is not deeper than the limit
     */
    private static boolean countsBelow(@NotNull final Object input, final int limit, final boolean noCollectionKeys) {
        final Deque<Iterator<?>> open = new ArrayDeque<>();
        open.push(javaChildren(input));
        int values = 0;
        while (!open.isEmpty()) {
            final Iterator<?> children = open.peek();
            if (!children.hasNext()) {
                open.pop();
                continue;
            }
            Object child = children.next();
            if (++values >= limit || open.size() >= MAX_DEPTH) {
                return false;
            }
            if (child instanceof java.util.Map.Entry<?, ?> entry) {
                if (noCollectionKeys && isJavaCollection(entry.getKey())) {
                    return false;
                }
                child = entry.getValue();
            }
            if (isJavaCollection(child)) {
                open.push(javaChildren(child));
            }
        }
        return true;
    }

    /**
     * Tells whether a value of SnakeYAML is a list, map or set, or an array.
     *
     * @param value the value
     * @return {@code true} for a list, map, set or array of objects
     */
    private static boolean isJavaCollection(@Nullable final Object value) {
        return value instanceof java.util.Map<?, ?> || value instanceof java.util.Collection<?>
                || value instanceof Object[];
    }

    /**
     * Returns the entries of a map, or the elements of a list, set or array.
     *
     * @param collection a value for which {@link #isJavaCollection(Object)} is {@code true}
     * @return the entries or elements; never {@code null}
     */
    @NotNull
    private static Iterator<?> javaChildren(@NotNull final Object collection) {
        if (collection instanceof java.util.Map<?, ?> map) {
            return map.entrySet().iterator();
        }
        if (collection instanceof Object[] array) {
            return java.util.Arrays.asList(array).iterator();
        }
        return ((java.util.Collection<?>) collection).iterator();
    }

    /**
     * Adds two counts and stops at half of {@link Long#MAX_VALUE}, so that further sums cannot overflow.
     *
     * @param a a count
     * @param b another count
     * @return the sum, at most half of {@link Long#MAX_VALUE}
     */
    private static long saturatedAdd(final long a, final long b) {
        final long sum = a + b;
        return sum < 0 ? Long.MAX_VALUE / 2 : Math.min(sum, Long.MAX_VALUE / 2);
    }

    /**
     * Creates the exception for a value that has no counterpart in another format.
     *
     * <p>The message names the class of the value and not the value, which can be private.</p>
     *
     * @param ops   the operations of the value's format; must not be {@code null}
     * @param value the value; must not be {@code null}
     * @param <U>   the type of the value
     * @return the exception to throw; never {@code null}
     */
    @NotNull
    public static <U> IllegalArgumentException unsupported(@NotNull final DynamicOps<U> ops,
                                                           @NotNull final U value) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        final String reason = ops.isMap(value)
                ? ops.getMapEntries(value).error().map(error -> ": " + error).orElse("")
                : "";
        return new IllegalArgumentException(
                "Cannot convert a value of " + value.getClass().getName() + " from " + ops + reason);
    }
}
