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
     * The deepest nesting of lists and maps inside a key of a map. A key is put into its map only when it is complete,
     * and the map then asks it for its hash code, which Java collections compute by calling themselves for each
     * level, so a key has a lower limit than the data around it.
     */
    public static final int MAX_KEY_DEPTH = 512;

    /**
     * The most values that a conversion or copy makes again for lists and maps that occur more than once in its
     * input. {@code SnakeYamlOps} publishes it as its {@code MAX_REPEATED_VALUES}.
     */
    public static final int MAX_REPEATED_VALUES = 100_000;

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
    public static void checkDepth(final int depth, @NotNull final Iterable<? extends Repeats.Open> open) {
        if (depth < MAX_DEPTH) {
            return;
        }
        final Map<Object, Boolean> seen = new IdentityHashMap<>();
        for (final Repeats.Open level : open) {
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
     * Returns the exception for a list or map that contains itself.
     *
     * @return the exception; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException containsItself() {
        return new IllegalArgumentException("A list or map contains itself");
    }

    /**
     * Returns the exception for lists and maps that occur so often that they would repeat too many values.
     *
     * @return the exception; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException repeatsTooMuch() {
        return new IllegalArgumentException("Lists and maps that occur more than once repeat more than "
                + MAX_REPEATED_VALUES + " values");
    }

    /**
     * Converts a value of one format into another format.
     *
     * <p>The kind of each value is found in this order: boolean, number, string, list, map. A value of none of these
     * kinds becomes {@link DynamicOps#empty()} of the target. A boolean is asked for first, so that 0 and 1 of a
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
     * @throws IllegalArgumentException if lists and maps are nested deeper than {@link #MAX_DEPTH}, if one of them
     *                                  contains itself, or if the ones that occur more than once would be converted
     *                                  with more than {@link #MAX_REPEATED_VALUES} values again
     */
    @NotNull
    public static <T, U> T convert(@NotNull final DynamicOps<T> target,
                                   @NotNull final DynamicOps<U> source,
                                   @NotNull final U input) {
        Preconditions.checkNotNull(target, "target must not be null");
        Preconditions.checkNotNull(source, "source must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        return new Conversion<>(target, source).run(input);
    }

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
     * the data of SnakeYAML. Only for such a source does a conversion count the values of lists and maps that occur
     * more than once against {@link #MAX_REPEATED_VALUES}; a source of unknown ops counts them too. A shared array or
     * object of a Gson or Jackson tree is converted at each place, as before.
     *
     * @param source the ops of the source
     * @return whether lists and maps that occur more than once are counted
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
         * The lists and maps of this conversion, told apart by identity, or {@code null} for a source whose lists
         * and maps occur in one place each, unless program code shares them, see {@link #sharesByParsing}.
         */
        @Nullable
        private final Repeats repeats;

        /**
         * The open lists and maps, the innermost one first.
         */
        private final Deque<Level<T, U>> open = new ArrayDeque<>();

        /**
         * The characters that keys of maps which are no texts take up as text so far, see {@link #countKeyText}.
         */
        private long keyText;

        /**
         * Creates a conversion.
         */
        Conversion(@NotNull final DynamicOps<T> target, @NotNull final DynamicOps<U> source) {
            this.target = target;
            this.source = source;
            this.repeats = sharesByParsing(source) ? new Repeats() : null;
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
                    if (this.repeats != null) {
                        this.repeats.leave(level.input, level.repeated);
                    }
                    final T result = level.finish(this.target);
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
                    count();
                    level.value = entry.second();
                    level.awaitingKey = true;
                    converted = start(key);
                } else {
                    @SuppressWarnings("unchecked")
                    final U element = Preconditions.checkNotNull((U) level.children.next(), "input must not be null");
                    count();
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
                final int keyDepth = keyDepth(this.open.peek());
                final boolean repeated = enter(value);
                this.open.push(new Level<>(value, list.result().orElseThrow().iterator(), false, repeated, keyDepth));
                return null;
            }
            final DataResult<Stream<Pair<U, U>>> map = this.source.getMapEntries(value);
            if (map.isSuccess()) {
                final int keyDepth = keyDepth(this.open.peek());
                final boolean repeated = enter(value);
                this.open.push(new Level<>(value, map.result().orElseThrow().iterator(), true, repeated, keyDepth));
                return null;
            }
            return this.target.empty();
        }

        /**
         * Checks the depth and tells whether a list or map is reached again, see {@link Repeats#enter}.
         */
        private boolean enter(@NotNull final U value) {
            if (this.repeats == null) {
                checkDepth(this.open.size(), this.open);
                return false;
            }
            checkDepth(this.open.size());
            return this.repeats.enter(value, this.open);
        }

        /**
         * Counts one value of the current list or map, see {@link Repeats#count()}.
         */
        private void count() {
            if (this.repeats != null) {
                this.repeats.count();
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
            final long length = scalar instanceof Number number ? textLength(number)
                    : scalar instanceof String text ? text.length() : 5;
            if (parent.keyDepth == 0 && length < MIN_COUNTED_KEY_LENGTH) {
                return; // A short number as a key
            }
            this.keyText += length + 2; // With the separator around it
            if (this.keyText > MAX_KEY_TEXT) {
                throw new IllegalArgumentException("Keys of maps that are no texts would be written with more than "
                        + MAX_KEY_TEXT + " characters");
            }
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
    private static final class Level<T, U> implements Repeats.Open {

        /**
         * The list or map in the source format.
         */
        final U input;

        /**
         * The elements, or the entries, that are left.
         */
        final Iterator<?> children;

        /**
         * Whether the list or map was reached before, see {@link Repeats#enter(Object, Iterable)}.
         */
        final boolean repeated;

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
        Level(@NotNull final U input, @NotNull final Iterator<?> children, final boolean map, final boolean repeated,
              final int keyDepth) {
            this.input = input;
            this.children = children;
            this.repeated = repeated;
            this.keyDepth = keyDepth;
            this.elements = map ? null : new ArrayList<>();
            this.entries = map ? new ArrayList<>() : null;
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
        T finish(@NotNull final DynamicOps<T> target) {
            return this.elements != null ? target.createList(this.elements.stream())
                    : target.createMap(this.entries.stream());
        }
    }
}
