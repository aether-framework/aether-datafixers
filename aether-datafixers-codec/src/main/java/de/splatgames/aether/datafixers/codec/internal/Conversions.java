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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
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
     */
    public static final int MAX_DEPTH = 512;

    /**
     * The most values that a copy makes again for lists, maps and sets that occur more than once in its input.
     * {@code SnakeYamlOps} publishes it as its {@code MAX_REPEATED_VALUES}.
     *
     * <p>The limit counts values and not distinct values: an input in which a few collections occur in many places
     * has few distinct values either way, whether it comes from YAML aliases or from a tree built in Java.</p>
     */
    public static final int MAX_REPEATED_VALUES = 100_000;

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
     * <p>Lists and maps are told apart by identity. One that occurs in several places of the input, such as a YAML
     * alias that SnakeYAML loaded as a second reference, is converted once per place; the values converted again in
     * this way may be at most {@link #MAX_REPEATED_VALUES}. A list or map that contains itself is refused.</p>
     *
     * @param source the operations of the input's format; must not be {@code null}
     * @param input  the value; must not be {@code null}
     * @param target the operations of the result's format; must not be {@code null}
     * @param <U>    the type of the input
     * @param <T>    the type of the result
     * @return the converted value; never {@code null}
     * @throws IllegalArgumentException if a value has no counterpart in the target format, if lists and maps are
     *                                  nested deeper than {@link #MAX_DEPTH}, if one of them contains itself, or if
     *                                  the ones that occur more than once would be converted to more than
     *                                  {@link #MAX_REPEATED_VALUES} values again
     */
    @NotNull
    public static <U, T> T convert(@NotNull final DynamicOps<U> source,
                                   @NotNull final U input,
                                   @NotNull final DynamicOps<T> target) {
        Preconditions.checkNotNull(source, "source must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(target, "target must not be null");
        return convert(source, input, target, 0, new Repeats());
    }

    /**
     * Converts a value that lies below a known number of lists and maps.
     *
     * @param source the operations of the input's format
     * @param input  the value
     * @param target the operations of the result's format
     * @param depth   the number of lists and maps around the value
     * @param repeats the lists and maps of this conversion
     * @param <U>     the type of the input
     * @param <T>     the type of the result
     * @return the converted value
     * @throws IllegalArgumentException if a value has no counterpart, or if a limit is reached
     */
    @NotNull
    private static <U, T> T convert(@NotNull final DynamicOps<U> source,
                                    @NotNull final U input,
                                    @NotNull final DynamicOps<T> target,
                                    final int depth,
                                    @NotNull final Repeats repeats) {
        // Boolean first, so that 0 and 1 of a format without booleans stay numbers
        final DataResult<Boolean> bool = source.getBooleanValue(input);
        if (bool.isSuccess()) {
            return target.createBoolean(bool.result().orElseThrow());
        }
        final DataResult<Number> number = source.getNumberValue(input);
        if (number.isSuccess()) {
            return target.createNumeric(number.result().orElseThrow());
        }
        final DataResult<String> string = source.getStringValue(input);
        if (string.isSuccess()) {
            return target.createString(string.result().orElseThrow());
        }
        final DataResult<Stream<U>> list = source.getList(input);
        if (list.isSuccess()) {
            checkDepth(depth);
            final boolean repeated = repeats.enter(input);
            try {
                final List<T> elements = new ArrayList<>();
                final Iterator<U> iterator = list.result().orElseThrow().iterator();
                while (iterator.hasNext()) {
                    final U element = iterator.next();
                    repeats.count();
                    elements.add(element != null
                            ? convert(source, element, target, depth + 1, repeats)
                            : target.empty());
                }
                return target.createList(elements.stream());
            } finally {
                repeats.leave(input, repeated);
            }
        }
        final DataResult<Stream<Pair<U, U>>> map = source.getMapEntries(input);
        if (map.isSuccess()) {
            checkDepth(depth);
            final boolean repeated = repeats.enter(input);
            try {
                final List<Pair<T, T>> entries = new ArrayList<>();
                final Iterator<Pair<U, U>> iterator = map.result().orElseThrow().iterator();
                while (iterator.hasNext()) {
                    final Pair<U, U> entry = iterator.next();
                    final U key = entry.first();
                    if (key == null) {
                        continue; // An entry without a key has no counterpart
                    }
                    final U value = entry.second();
                    repeats.count();
                    entries.add(Pair.of(convert(source, key, target, depth + 1, repeats),
                            value != null ? convert(source, value, target, depth + 1, repeats) : target.empty()));
                }
                return target.createMap(entries.stream());
            } finally {
                repeats.leave(input, repeated);
            }
        }
        if (isNull(source, input)) {
            return target.empty();
        }
        throw unsupported(source, input);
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
     * Creates the exception for collections that occur more than once and would make more than
     * {@link #MAX_REPEATED_VALUES} values again.
     *
     * @return the exception to throw; never {@code null}
     */
    @NotNull
    public static IllegalArgumentException repeatsTooMuch() {
        return new IllegalArgumentException("Lists, maps or sets that occur more than once repeat more than "
                + MAX_REPEATED_VALUES + " values");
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

    /**
     * The lists and maps of one conversion, told apart by identity, never by {@code equals} or {@code hashCode},
     * which would not end for one that contains itself.
     *
     * <p>Used for one conversion on one thread.</p>
     */
    private static final class Repeats {

        /**
         * The lists and maps that are being converted, from the root down to the current one.
         */
        private final Set<Object> open = Collections.newSetFromMap(new IdentityHashMap<>());

        /**
         * The lists and maps that were reached before.
         */
        private final Set<Object> reached = Collections.newSetFromMap(new IdentityHashMap<>());

        /**
         * The number of lists and maps on the current path that were reached before.
         */
        private int repeats;

        /**
         * The number of values converted inside lists and maps that were reached before.
         */
        private int repeatedValues;

        /**
         * Starts the conversion of a list or map.
         *
         * @param collection the list or map
         * @return whether it was reached before; to be passed to {@link #leave(Object, boolean)}
         * @throws IllegalArgumentException if it contains itself
         */
        boolean enter(@NotNull final Object collection) {
            if (!this.open.add(collection)) {
                throw containsItself();
            }
            final boolean repeated = !this.reached.add(collection);
            if (repeated) {
                this.repeats++;
            }
            return repeated;
        }

        /**
         * Counts one value of the current list or map.
         *
         * @throws IllegalArgumentException if more than {@link #MAX_REPEATED_VALUES} values were converted again
         */
        void count() {
            if (this.repeats > 0 && ++this.repeatedValues > MAX_REPEATED_VALUES) {
                throw repeatsTooMuch();
            }
        }

        /**
         * Ends the conversion of a list or map.
         *
         * @param collection the list or map
         * @param repeated   the result of {@link #enter(Object)}
         */
        void leave(@NotNull final Object collection, final boolean repeated) {
            if (repeated) {
                this.repeats--;
            }
            this.open.remove(collection);
        }
    }
}
