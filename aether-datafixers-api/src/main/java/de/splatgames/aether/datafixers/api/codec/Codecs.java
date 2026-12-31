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

package de.splatgames.aether.datafixers.api.codec;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.internal.ReadDepth;
import de.splatgames.aether.datafixers.api.internal.SharedReads;
import de.splatgames.aether.datafixers.api.internal.ValueText;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Factory class providing primitive codecs and codec combinators.
 *
 * <p>This class serves as the primary entry point for obtaining commonly-used
 * codecs for Java primitive types, collections, and common patterns. All codecs provided here are thread-safe and
 * reusable.</p>
 *
 * <h2>Primitive Codecs</h2>
 * <p>The following primitive codecs are available as static fields:</p>
 * <ul>
 *   <li>{@link #BOOL} - Boolean values</li>
 *   <li>{@link #INT} - Integer values (32-bit signed)</li>
 *   <li>{@link #LONG} - Long values (64-bit signed)</li>
 *   <li>{@link #FLOAT} - Float values (32-bit floating point)</li>
 *   <li>{@link #DOUBLE} - Double values (64-bit floating point)</li>
 *   <li>{@link #BYTE} - Byte values (8-bit signed)</li>
 *   <li>{@link #SHORT} - Short values (16-bit signed)</li>
 *   <li>{@link #STRING} - String values</li>
 * </ul>
 *
 * <h2>Collection Codecs</h2>
 * <p>Factory methods for creating collection-based codecs:</p>
 * <ul>
 *   <li>{@link #list(Codec)} - Encodes/decodes {@code List<A>}</li>
 *   <li>{@link #optional(Codec)} - Encodes/decodes {@code Optional<A>}</li>
 *   <li>{@link #either(Codec, Codec)} - Encodes/decodes {@link Either}</li>
 *   <li>{@link #pair(Codec, Codec)} - Encodes/decodes {@link Pair}</li>
 * </ul>
 *
 * <h2>Bounded Codecs</h2>
 * <p>Factory methods for creating value-constrained codecs:</p>
 * <ul>
 *   <li>{@link #intRange(int, int)} - Integer with min/max bounds</li>
 *   <li>{@link #floatRange(float, float)} - Float with min/max bounds</li>
 *   <li>{@link #doubleRange(double, double)} - Double with min/max bounds</li>
 *   <li>{@link #nonEmptyString()} - Non-empty string validation</li>
 * </ul>
 *
 * <h2>Usage Examples</h2>
 * <pre>{@code
 * // Using primitive codecs
 * DataResult<JsonElement> json = Codecs.INT.encodeStart(GsonOps.INSTANCE, 42);
 * DataResult<Integer> value = Codecs.INT.parse(GsonOps.INSTANCE, jsonElement);
 *
 * // Creating a list codec
 * Codec<List<String>> stringListCodec = Codecs.list(Codecs.STRING);
 *
 * // Using bounded codecs
 * Codec<Integer> ageCodec = Codecs.intRange(0, 150);
 *
 * // Combining with fieldOf for record codecs
 * Codec<Person> personCodec = RecordCodecBuilder.create(instance ->
 *     instance.group(
 *         Codecs.STRING.fieldOf("name").forGetter(Person::name),
 *         Codecs.intRange(0, 150).fieldOf("age").forGetter(Person::age)
 *     ).apply(instance, Person::new)
 * );
 * }</pre>
 *
 * <h2>Thread Safety</h2>
 * <p>All codecs provided by this class are stateless and thread-safe.
 * They can be safely shared across multiple threads.</p>
 *
 * @author Erik Pförtner
 * @see Codec
 * @see MapCodec
 * @see RecordCodecBuilder
 * @since 0.1.0
 */
public final class Codecs {

    /**
     * The most characters of a nested error message that the message of {@link #either(Codec, Codec)} keeps for each
     * side, and the most characters of the element errors that the message of {@link #list(Codec)} keeps: {@value}.
     *
     * <p>A longer message keeps its first and last {@value} / 2 characters, so that the innermost cause at its end
     * stays, with the number of characters left out between them; a list names the number of element errors left
     * out. Without the limit, the message of two recursive alternatives that both fail would double with
     * every level of the data.</p>
     *
     * @since 1.0.0
     */
    public static final int MAX_NESTED_MESSAGE_LENGTH = 1_000;

    /**
     * Codec for {@link Boolean} values.
     *
     * <p>Encodes boolean values using {@link DynamicOps#createBoolean(boolean)}
     * and decodes using {@link DynamicOps#getBooleanValue(Object)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a boolean
     * DataResult<JsonElement> json = Codecs.BOOL.encodeStart(GsonOps.INSTANCE, true);
     * // Result: JsonPrimitive(true)
     *
     * // Decode a boolean
     * DataResult<Boolean> value = Codecs.BOOL.parse(GsonOps.INSTANCE, new JsonPrimitive(false));
     * // Result: false
     * }</pre>
     *
     * @see DynamicOps#createBoolean(boolean)
     * @see DynamicOps#getBooleanValue(Object)
     */
    @NotNull
    public static final Codec<Boolean> BOOL = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Boolean input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createBoolean(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Boolean, T>> decode(@NotNull final DynamicOps<T> ops,
                                                       @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getBooleanValue(input).map(b -> Pair.of(b, ops.empty()));
        }
    };

    /**
     * Codec for {@link Integer} values (32-bit signed integers).
     *
     * <p>Encodes integer values using {@link DynamicOps#createInt(int)}
     * and decodes using {@link DynamicOps#getNumberValue(Object)}, converting the result to an int. A number that
     * is out of the range of {@code int} or has a fraction is an error; {@code 3.0} is accepted as {@code 3}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode an integer
     * DataResult<JsonElement> json = Codecs.INT.encodeStart(GsonOps.INSTANCE, 42);
     *
     * // Decode an integer
     * DataResult<Integer> value = Codecs.INT.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createInt(int)
     * @see DynamicOps#getNumberValue(Object)
     * @see #intRange(int, int)
     */
    @NotNull
    public static final Codec<Integer> INT = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Integer input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createInt(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Integer, T>> decode(@NotNull final DynamicOps<T> ops,
                                                       @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getNumberValue(input)
                    .flatMap(n -> toInteger(n, Integer.MIN_VALUE, Integer.MAX_VALUE, "int"))
                    .map(n -> Pair.of(n.intValue(), ops.empty()));
        }
    };
    /**
     * Codec for {@link Long} values (64-bit signed integers).
     *
     * <p>Encodes long values using {@link DynamicOps#createLong(long)}
     * and decodes using {@link DynamicOps#getNumberValue(Object)}, converting the result to a long. A number that
     * is out of the range of {@code long} or has a fraction is an error; {@code 3.0} is accepted as {@code 3}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a long
     * DataResult<JsonElement> json = Codecs.LONG.encodeStart(GsonOps.INSTANCE, 9876543210L);
     *
     * // Decode a long
     * DataResult<Long> value = Codecs.LONG.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createLong(long)
     * @see DynamicOps#getNumberValue(Object)
     */
    @NotNull
    public static final Codec<Long> LONG = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Long input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createLong(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Long, T>> decode(@NotNull final DynamicOps<T> ops,
                                                    @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getNumberValue(input)
                    .flatMap(n -> toInteger(n, Long.MIN_VALUE, Long.MAX_VALUE, "long"))
                    .map(n -> Pair.of(n, ops.empty()));
        }
    };
    /**
     * Codec for {@link Float} values (32-bit floating point).
     *
     * <p>Encodes float values using {@link DynamicOps#createFloat(float)}
     * and decodes using {@link DynamicOps#getNumberValue(Object)}, converting the result to a float with
     * {@link Number#floatValue()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a float
     * DataResult<JsonElement> json = Codecs.FLOAT.encodeStart(GsonOps.INSTANCE, 3.14f);
     *
     * // Decode a float
     * DataResult<Float> value = Codecs.FLOAT.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createFloat(float)
     * @see DynamicOps#getNumberValue(Object)
     * @see #floatRange(float, float)
     */
    @NotNull
    public static final Codec<Float> FLOAT = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Float input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createFloat(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Float, T>> decode(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getNumberValue(input).map(n -> Pair.of(n.floatValue(), ops.empty()));
        }
    };
    /**
     * Codec for {@link Double} values (64-bit floating point).
     *
     * <p>Encodes double values using {@link DynamicOps#createDouble(double)}
     * and decodes using {@link DynamicOps#getNumberValue(Object)}, converting the result to a double with
     * {@link Number#doubleValue()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a double
     * DataResult<JsonElement> json = Codecs.DOUBLE.encodeStart(GsonOps.INSTANCE, 3.14159265358979);
     *
     * // Decode a double
     * DataResult<Double> value = Codecs.DOUBLE.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createDouble(double)
     * @see DynamicOps#getNumberValue(Object)
     * @see #doubleRange(double, double)
     */
    @NotNull
    public static final Codec<Double> DOUBLE = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Double input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createDouble(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Double, T>> decode(@NotNull final DynamicOps<T> ops,
                                                      @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getNumberValue(input).map(n -> Pair.of(n.doubleValue(), ops.empty()));
        }
    };
    /**
     * Codec for {@link Byte} values (8-bit signed integers).
     *
     * <p>Encodes byte values using {@link DynamicOps#createByte(byte)}
     * and decodes using {@link DynamicOps#getNumberValue(Object)}, converting the result to a byte. A number that
     * is out of the range of {@code byte} or has a fraction is an error; {@code 3.0} is accepted as {@code 3}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a byte
     * DataResult<JsonElement> json = Codecs.BYTE.encodeStart(GsonOps.INSTANCE, (byte) 127);
     *
     * // Decode a byte
     * DataResult<Byte> value = Codecs.BYTE.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createByte(byte)
     * @see DynamicOps#getNumberValue(Object)
     */
    @NotNull
    public static final Codec<Byte> BYTE = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Byte input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createByte(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Byte, T>> decode(@NotNull final DynamicOps<T> ops,
                                                    @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getNumberValue(input)
                    .flatMap(n -> toInteger(n, Byte.MIN_VALUE, Byte.MAX_VALUE, "byte"))
                    .map(n -> Pair.of(n.byteValue(), ops.empty()));
        }
    };
    /**
     * Codec for {@link Short} values (16-bit signed integers).
     *
     * <p>Encodes short values using {@link DynamicOps#createShort(short)}
     * and decodes using {@link DynamicOps#getNumberValue(Object)}, converting the result to a short. A number that
     * is out of the range of {@code short} or has a fraction is an error; {@code 3.0} is accepted as {@code 3}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a short
     * DataResult<JsonElement> json = Codecs.SHORT.encodeStart(GsonOps.INSTANCE, (short) 32767);
     *
     * // Decode a short
     * DataResult<Short> value = Codecs.SHORT.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createShort(short)
     * @see DynamicOps#getNumberValue(Object)
     */
    @NotNull
    public static final Codec<Short> SHORT = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Short input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createShort(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<Short, T>> decode(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getNumberValue(input)
                    .flatMap(n -> toInteger(n, Short.MIN_VALUE, Short.MAX_VALUE, "short"))
                    .map(n -> Pair.of(n.shortValue(), ops.empty()));
        }
    };
    /**
     * Codec for {@link String} values.
     *
     * <p>Encodes string values using {@link DynamicOps#createString(String)}
     * and decodes using {@link DynamicOps#getStringValue(Object)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Encode a string
     * DataResult<JsonElement> json = Codecs.STRING.encodeStart(GsonOps.INSTANCE, "Hello, World!");
     *
     * // Decode a string
     * DataResult<String> value = Codecs.STRING.parse(GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @see DynamicOps#createString(String)
     * @see DynamicOps#getStringValue(Object)
     * @see #nonEmptyString()
     */
    @NotNull
    public static final Codec<String> STRING = new Codec<>() {
        /**
         * {@inheritDoc}
         *
         * @param input {@inheritDoc}
         * @param ops {@inheritDoc}
         * @param prefix {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final String input,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            Preconditions.checkNotNull(input, "input must not be null");
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(prefix, "prefix must not be null");
            return DataResult.success(ops.createString(input));
        }

        /**
         * {@inheritDoc}
         *
         * @param ops {@inheritDoc}
         * @param input {@inheritDoc}
         * @return {@inheritDoc}
         */
        @NotNull
        @Override
        public <T> DataResult<Pair<String, T>> decode(@NotNull final DynamicOps<T> ops,
                                                      @NotNull final T input) {
            Preconditions.checkNotNull(ops, "ops must not be null");
            Preconditions.checkNotNull(input, "input must not be null");
            return ops.getStringValue(input).map(s -> Pair.of(s, ops.empty()));
        }
    };

    /**
     * Private constructor to prevent instantiation.
     *
     * <p>This class is a utility class containing only static fields and methods.</p>
     */
    private Codecs() {
        // private constructor to prevent instantiation
    }

    /**
     * Converts a number to an integer without changing its value.
     *
     * @param number the decoded number, must not be {@code null}
     * @param min    the smallest value of the target type
     * @param max    the largest value of the target type
     * @param type   the name of the target type for the error message, must not be {@code null}
     * @return the value, or an error if the number is out of range or has a fraction, never {@code null}
     */
    @NotNull
    private static DataResult<Long> toInteger(@NotNull final Number number,
                                              final long min,
                                              final long max,
                                              @NotNull final String type) {
        final BigDecimal value;
        try {
            if (number instanceof BigDecimal decimal) {
                value = decimal;
            } else if (number instanceof Double || number instanceof Float) {
                // The exact value: the text of a large double is rounded
                value = new BigDecimal(number.doubleValue());
            } else {
                value = new BigDecimal(number.toString());
            }
        } catch (final NumberFormatException e) {
            // NaN and the infinities
            return DataResult.error("Number is not finite and not a valid " + type);
        }
        if (value.compareTo(BigDecimal.valueOf(min)) < 0 || value.compareTo(BigDecimal.valueOf(max)) > 0) {
            return DataResult.error("Number is out of range for " + type);
        }
        // Compare the magnitude first: expanding a number such as 1e-999999999 would need too much memory
        final boolean belowOne = value.signum() != 0 && (long) value.precision() - value.scale() <= 0;
        if (belowOne || value.compareTo(BigDecimal.valueOf(value.longValue())) != 0) {
            return DataResult.error("Number has a fraction and is not a valid " + type);
        }
        return DataResult.success(value.longValue());
    }

    /**
     * Creates a codec for {@link List} values from an element codec.
     *
     * <p>The resulting codec encodes lists as arrays in the target format and
     * decodes arrays back into lists. During decoding, if some elements fail to decode, the codec returns a partial
     * result containing successfully decoded elements along with error information.</p>
     *
     * <h4>Encoding Behavior</h4>
     * <ul>
     *   <li>Each element is encoded using the provided element codec</li>
     *   <li>If any element fails to encode, the entire encoding fails</li>
     *   <li>Result is created via {@link DynamicOps#createList(java.util.stream.Stream)}</li>
     * </ul>
     *
     * <h4>Decoding Behavior</h4>
     * <ul>
     *   <li>Each element in the input list is decoded individually</li>
     *   <li>Partial success is supported: successfully decoded elements are preserved</li>
     *   <li>Error messages for failed elements are aggregated, up to {@link #MAX_NESTED_MESSAGE_LENGTH}
     *       characters; the message names the number of errors left out</li>
     *   <li>Data of SnakeYAML, whose lists and maps can occur in several places through aliases, is counted
     *       before anything is read: if reading it at all its places would make more values again than
     *       {@code SnakeYamlOps.MAX_REPEATED_VALUES} and {@code MAX_REPEAT_FACTOR} allow, if lists and maps are
     *       nested deeper than {@code SnakeYamlOps.MAX_DEPTH}, or if a list or map contains itself, the result is an
     *       error, as for a conversion into Gson or Jackson. One parse counts its input once; a list or field read
     *       without a parse counts its own input, and the reads inside it count nothing. A codec of the application
     *       that reads the elements of a list itself is counted in full only when it is called with
     *       {@code parse}: with {@code decode}, each element it reads is counted on its own</li>
     *   <li>Lists and maps nested more than 128 levels inside each other, in any format, counting the lists of this
     *       codec and the fields of {@link Codec#fieldOf(String)} and {@link Codec#optionalFieldOf(String)}, are not
     *       read: the result is an error. For the common codecs of the library, the default stack of a thread holds
     *       this depth with room to spare; codecs that wrap each level in many more codecs can run out of stack
     *       before it, and then get an error. On a thread with a smaller stack that ends before the depth, the
     *       outermost of these reads returns an error in place of the {@link StackOverflowError}; this is a last
     *       resort, as the stack can also end in other code that runs at that moment. Give threads that read
     *       untrusted data at least the default stack</li>
     *   <li>A refusal for one of these limits is final until the outermost read of the thread ends: every later list
     *       or field of the same read returns it, {@link #either(Codec, Codec)} and {@link Codec#orElse(Codec)} return
     *       it instead of trying their other codec, and {@link #optional(Codec)} returns it, so such data never
     *       decodes to another value</li>
     * </ul>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create a list codec for strings
     * Codec<List<String>> stringListCodec = Codecs.list(Codecs.STRING);
     *
     * // Encode a list
     * List<String> names = List.of("Alice", "Bob", "Charlie");
     * DataResult<JsonElement> json = stringListCodec.encodeStart(GsonOps.INSTANCE, names);
     * // Result: ["Alice", "Bob", "Charlie"]
     *
     * // Decode a list
     * DataResult<List<String>> decoded = stringListCodec.parse(GsonOps.INSTANCE, jsonArray);
     * }</pre>
     *
     * @param elementCodec the codec for individual list elements, must not be {@code null}
     * @param <A>          the type of elements in the list
     * @return a new codec for {@code List<A>}, never {@code null}
     * @throws NullPointerException if {@code elementCodec} is {@code null}
     * @see Codec#listOf()
     */
    @NotNull
    public static <A> Codec<List<A>> list(@NotNull final Codec<A> elementCodec) {
        Preconditions.checkNotNull(elementCodec, "elementCodec must not be null");
        return new Codec<>() {
            /**
             * {@inheritDoc}
             *
             * @param input {@inheritDoc}
             * @param ops {@inheritDoc}
             * @param prefix {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final List<A> input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                Preconditions.checkNotNull(input, "input must not be null");
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(prefix, "prefix must not be null");
                final List<T> encoded = new ArrayList<>(input.size());
                for (final A element : input) {
                    final DataResult<T> result = elementCodec.encodeStart(ops, element);
                    if (result.isError()) {
                        return result.map(t -> ops.emptyList());
                    }
                    encoded.add(result.result().orElseThrow());
                }
                return DataResult.success(ops.createList(encoded.stream()));
            }

            /**
             * {@inheritDoc}
             *
             * @param ops {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<Pair<List<A>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                           @NotNull final T input) {
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final ReadDepth.Scope read = ReadDepth.enter();
                try {
                    final SharedReads reads = SharedReads.enter(ops, input);
                    try {
                        final String refusal = reads.refusal();
                        if (refusal != null) {
                            return DataResult.error(refusal);
                        }
                        final String limit = ReadDepth.check(read);
                        if (limit != null) {
                            return DataResult.error(limit);
                        }
                        return ops.getList(input).flatMap(stream -> {
                            final List<A> result = new ArrayList<>();
                            final List<String> errors = new ArrayList<>();

                            stream.forEach(element -> {
                                final DataResult<A> decoded = elementCodec.parse(ops, element);
                                if (decoded.isSuccess()) {
                                    result.add(decoded.result().orElseThrow());
                                } else {
                                    errors.add(decoded.error().orElse("Unknown error"));
                                }
                            });

                            if (!errors.isEmpty()) {
                                return DataResult.error(listErrors(errors), Pair.of(result, ops.empty()));
                            }
                            return DataResult.success(Pair.of(result, ops.empty()));
                        });
                    } finally {
                        reads.leave();
                    }
                } catch (final StackOverflowError e) {
                    if (read.depth() > 1) {
                        throw e; // Only the outermost read has the stack to return a result
                    }
                    return DataResult.error(ReadDepth.recover());
                } finally {
                    read.ended = true; // First: a field write needs no stack, see ReadDepth
                    ReadDepth.leave(read);
                }
            }
        };
    }

    /**
     * Creates a codec for {@link Optional} values from a base codec.
     *
     * <p>The resulting codec handles both present and absent values:</p>
     * <ul>
     *   <li><b>Encoding:</b> An empty Optional writes nothing and returns the prefix unchanged, which is
     *       {@link DynamicOps#empty()} for {@link Codec#encodeStart(DynamicOps, Object)};
     *       a present Optional encodes its contained value using the base codec</li>
     *   <li><b>Decoding:</b> The missing value, {@link DynamicOps#empty()} ({@code null} in most formats), is
     *       {@code Optional.empty()}. Any other value is decoded with the base codec and wrapped in
     *       {@code Optional.of()}; if the base codec fails, the result is its error, with its partial result wrapped
     *       in {@code Optional.of()}</li>
     * </ul>
     *
     * <p>A value that is there but does not fit is therefore an error, as for {@link Codec#optionalFieldOf(String)},
     * and not an absent value: reading and writing data once never drops a value of the wrong type. The base codec
     * never sees the missing value, so an {@code Optional.of(value)} whose value encodes to
     * {@link DynamicOps#empty()} reads back as {@code Optional.empty()}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Create an optional string codec
     * Codec<Optional<String>> optionalStringCodec = Codecs.optional(Codecs.STRING);
     *
     * // Encode a present value
     * DataResult<JsonElement> present = optionalStringCodec.encodeStart(
     *     GsonOps.INSTANCE, Optional.of("hello"));
     * // Result: "hello"
     *
     * // Encode an absent value
     * DataResult<JsonElement> absent = optionalStringCodec.encodeStart(
     *     GsonOps.INSTANCE, Optional.empty());
     * // Result: JsonNull
     *
     * // Decode: null is Optional.empty(), a text is Optional.of(text)
     * optionalStringCodec.parse(GsonOps.INSTANCE, JsonNull.INSTANCE);         // Success[Optional.empty]
     * optionalStringCodec.parse(GsonOps.INSTANCE, new JsonPrimitive("hi"));   // Success[Optional[hi]]
     *
     * // A value of the wrong type is an error, not an absent value
     * optionalStringCodec.parse(GsonOps.INSTANCE, new JsonPrimitive(42));     // Error
     * }</pre>
     *
     * <p><b>Null handling:</b> The inner codec must never decode to {@code null}.
     * If the inner codec successfully decodes but produces a null value, this codec
     * returns a {@link DataResult} error.</p>
     *
     * @param codec the base codec for the optional value, must not be {@code null}
     * @param <A>   the type of the optional value
     * @return a new codec for {@code Optional<A>}, never {@code null}
     * @throws NullPointerException if {@code codec} is {@code null}
     * @see Codec#optionalOf()
     */
    @NotNull
    public static <A> Codec<Optional<A>> optional(@NotNull final Codec<A> codec) {
        Preconditions.checkNotNull(codec, "codec must not be null");
        return new Codec<>() {
            /**
             * {@inheritDoc}
             *
             * @param input {@inheritDoc}
             * @param ops {@inheritDoc}
             * @param prefix {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final Optional<A> input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                Preconditions.checkNotNull(input, "input must not be null");
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(prefix, "prefix must not be null");
                return input
                        .<DataResult<T>>map(a -> codec.encode(a, ops, prefix))
                        .orElseGet(() -> DataResult.success(prefix));
            }

            /**
             * {@inheritDoc}
             *
             * @param ops {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<Pair<Optional<A>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                               @NotNull final T input) {
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final ReadDepth.Scope held = ReadDepth.hold();
                try {
                    // Only the missing value is empty; any other value has to fit, so that nothing is lost on writing
                    if (input.equals(ops.empty())) {
                        return DataResult.success(Pair.of(Optional.empty(), input));
                    }
                    return codec.decode(ops, input).flatMap(p -> {
                        final A value = p.first();
                        if (value == null) {
                            return DataResult.error(() -> "Decoded value is null (expected non-null).");
                        }
                        return DataResult.success(Pair.of(Optional.of(value), p.second()));
                    });
                } finally {
                    held.ended = true;
                    ReadDepth.release(held);
                }
            }
        };
    }

    /**
     * Creates a codec for {@link Either} values from two component codecs.
     *
     * <p>The resulting codec attempts to use one of two codecs based on the
     * value or input:</p>
     * <ul>
     *   <li><b>Encoding:</b> Uses the left codec for {@link Either#left(Object)} values,
     *       the right codec for {@link Either#right(Object)} values</li>
     *   <li><b>Decoding:</b> Attempts the left codec first; if it fails, attempts
     *       the right codec; if both fail, returns an error with both messages, each one cut after
     *       {@link #MAX_NESTED_MESSAGE_LENGTH} characters. If a limit of reading refused the input in the left
     *       codec, such as the depth or the count of SnakeYAML data described for {@link #list(Codec)}, the right
     *       codec is not tried and the result is the error of the left one, so that such data never decodes to the
     *       right value</li>
     * </ul>
     *
     * <p><b>Running time:</b> both codecs read the same input. If both of them contain this codec again, such as two
     * alternatives of a recursive type that both read a nested value, a value that neither matches is read twice per
     * level, and the time grows with 2 to the power of its depth. Let only one alternative read the nested value, or
     * use a tag that decides the alternative, such as {@code DSL.taggedChoice}.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * // Create a codec that accepts either a string or an integer
     * Codec<Either<String, Integer>> stringOrInt =
     *     Codecs.either(Codecs.STRING, Codecs.INT);
     *
     * // Encode a left value
     * DataResult<JsonElement> left = stringOrInt.encodeStart(
     *     GsonOps.INSTANCE, Either.left("hello"));
     * // Result: "hello"
     *
     * // Encode a right value
     * DataResult<JsonElement> right = stringOrInt.encodeStart(
     *     GsonOps.INSTANCE, Either.right(42));
     * // Result: 42
     *
     * // Decode - tries left first, then right
     * DataResult<Either<String, Integer>> decoded = stringOrInt.parse(
     *     GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @param left  the codec for left values, must not be {@code null}
     * @param right the codec for right values, must not be {@code null}
     * @param <L>   the type of left values
     * @param <R>   the type of right values
     * @return a new codec for {@code Either<L, R>}, never {@code null}
     * @throws NullPointerException if {@code left} or {@code right} is {@code null}
     * @see Either
     * @see Codec#either(Codec, Codec)
     */
    @NotNull
    public static <L, R> Codec<Either<L, R>> either(@NotNull final Codec<L> left,
                                                    @NotNull final Codec<R> right) {
        Preconditions.checkNotNull(left, "left must not be null");
        Preconditions.checkNotNull(right, "right must not be null");
        return new Codec<>() {
            /**
             * {@inheritDoc}
             *
             * @param input {@inheritDoc}
             * @param ops {@inheritDoc}
             * @param prefix {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final Either<L, R> input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                Preconditions.checkNotNull(input, "input must not be null");
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(prefix, "prefix must not be null");
                return input.fold(
                        l -> left.encode(l, ops, prefix),
                        r -> right.encode(r, ops, prefix)
                );
            }

            /**
             * {@inheritDoc}
             *
             * @param ops {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<Pair<Either<L, R>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                                @NotNull final T input) {
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final ReadDepth.Scope held = ReadDepth.hold();
                try {
                    final DataResult<Pair<L, T>> leftResult = left.decode(ops, input);
                    if (leftResult.isSuccess()) {
                        return leftResult.flatMap(p -> {
                            final L l = p.first();
                            if (l == null) {
                                return DataResult.error(() -> "Left codec decoded null (expected non-null).");
                            }
                            return DataResult.success(Pair.of(Either.left(l), p.second()));
                        });
                    }

                    final String limit = ReadDepth.refusal();
                    if (limit != null) {
                        return DataResult.error(limit); // A limit refused the data: no other value from the right codec
                    }
                    final DataResult<Pair<R, T>> rightResult = right.decode(ops, input);
                    if (rightResult.isSuccess()) {
                        return rightResult.flatMap(p -> {
                            final R r = p.first();
                            if (r == null) {
                                return DataResult.error(() -> "Right codec decoded null (expected non-null).");
                            }
                            return DataResult.success(Pair.of(Either.right(r), p.second()));
                        });
                    }

                    return DataResult.error("Neither left nor right codec matched: "
                            + shorten(leftResult.error().orElse("?")) + " / " + shorten(rightResult.error().orElse("?")));
                } finally {
                    held.ended = true;
                    ReadDepth.release(held);
                }
            }
        };
    }

    /**
     * Creates a codec for {@link Pair} values from two component codecs.
     *
     * <p>The resulting codec sequences two codecs, where the second codec
     * operates on the remaining input from the first codec. Both codecs have to work on the same object, for example two
     * codecs created with {@link Codec#fieldOf(String)} and {@link MapCodec#codec()}. Two primitive codecs have no place
     * for a second value: encoding with them is an error.</p>
     *
     * <h4>Behavior</h4>
     * <ul>
     *   <li><b>Encoding:</b> Encodes the first value, then encodes the second
     *       value into the result of the first encoding. If that would replace the first value, because one of the
     *       results is not an object, the encoding fails</li>
     *   <li><b>Decoding:</b> Decodes the first value, then decodes the second
     *       value from the remaining input of the first decode</li>
     * </ul>
     *
     * <p>The two codecs must not use the same field names: if both write the same field, the value of the second codec
     * replaces the one of the first without an error.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * // Create a pair codec for (String, Integer)
     * Codec<Pair<String, Integer>> nameAgePair =
     *     Codecs.pair(
     *         Codecs.STRING.fieldOf("name").codec(),
     *         Codecs.INT.fieldOf("age").codec()
     *     );
     *
     * // Encode a pair
     * Pair<String, Integer> data = Pair.of("Alice", 30);
     * DataResult<JsonElement> json = nameAgePair.encodeStart(GsonOps.INSTANCE, data);
     * // Result: {"name": "Alice", "age": 30}
     *
     * // Decode a pair
     * DataResult<Pair<String, Integer>> decoded = nameAgePair.parse(
     *     GsonOps.INSTANCE, jsonElement);
     * }</pre>
     *
     * @param first  the codec for the first element of the pair, must not be {@code null}
     * @param second the codec for the second element of the pair, must not be {@code null}
     * @param <F>    the type of the first element
     * @param <S>    the type of the second element
     * @return a new codec for {@code Pair<F, S>}, never {@code null}
     * @throws NullPointerException if {@code first} or {@code second} is {@code null}
     * @see Pair
     * @see Codec#pair(Codec, Codec)
     */
    @NotNull
    public static <F, S> Codec<Pair<F, S>> pair(@NotNull final Codec<F> first,
                                                @NotNull final Codec<S> second) {
        Preconditions.checkNotNull(first, "first must not be null");
        Preconditions.checkNotNull(second, "second must not be null");
        return new Codec<>() {
            /**
             * {@inheritDoc}
             *
             * @param input {@inheritDoc}
             * @param ops {@inheritDoc}
             * @param prefix {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final Pair<F, S> input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                Preconditions.checkNotNull(input, "input must not be null");
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(prefix, "prefix must not be null");
                return first.encode(Preconditions.checkNotNull(input.first(), "pair first must not be null"), ops, prefix)
                        .flatMap(t -> second.encode(Preconditions.checkNotNull(input.second(), "pair second must not be null"), ops, t)
                                .flatMap(result -> requireNothingDropped(ops, t, result)));
            }

            /**
             * {@inheritDoc}
             *
             * @param ops {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<Pair<Pair<F, S>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                              @NotNull final T input) {
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                final ReadDepth.Scope held = ReadDepth.hold();
                try {
                    return first.decode(ops, input).flatMap(p1 ->
                            second.decode(ops, Preconditions.checkNotNull(p1.second(), "first decode remainder must not be null")).map(p2 ->
                                    Pair.of(
                                            Pair.of(
                                                    Preconditions.checkNotNull(p1.first(), "first decode value must not be null"),
                                                    Preconditions.checkNotNull(p2.first(), "second decode value must not be null")
                                            ),
                                            Preconditions.checkNotNull(p2.second(), "second decode remainder must not be null")
                                    )
                            )
                    );
                } finally {
                    held.ended = true;
                    ReadDepth.release(held);
                }
            }
        };
    }

    /**
     * Returns the message for the elements of a list that could not be read.
     *
     * <p>The errors are joined until {@link #MAX_NESTED_MESSAGE_LENGTH} characters are reached; each one is shortened
     * with {@link #shorten(String)}, and the number of errors left out ends the message.</p>
     *
     * @param errors the messages of the elements, at least one
     * @return the message, never {@code null}
     */
    @NotNull
    private static String listErrors(@NotNull final List<String> errors) {
        final String prefix = "Errors decoding list: ";
        final StringBuilder message = new StringBuilder(prefix);
        int shown = 0;
        for (final String error : errors) {
            if (shown > 0) {
                if (message.length() - prefix.length() >= MAX_NESTED_MESSAGE_LENGTH) {
                    break;
                }
                message.append(", ");
            }
            message.append(shorten(error));
            shown++;
        }
        if (shown < errors.size()) {
            message.append(", and ").append(errors.size() - shown).append(" more errors");
        }
        return message.toString();
    }

    /**
     * Shortens a nested error message to its first and last {@link #MAX_NESTED_MESSAGE_LENGTH} / 2 characters.
     *
     * <p>The beginning names the outer value and the end names the innermost cause, such as a limit that was reached,
     * so both are kept, and the number of characters left out stands between them. A character outside the Basic
     * Multilingual Plane is never split.</p>
     *
     * @param message the message
     * @return the message, or its beginning and end
     */
    @NotNull
    private static String shorten(@NotNull final String message) {
        if (message.length() <= MAX_NESTED_MESSAGE_LENGTH) {
            return message;
        }
        int head = MAX_NESTED_MESSAGE_LENGTH / 2;
        if (Character.isHighSurrogate(message.charAt(head - 1))) {
            head--; // Do not split a character outside the Basic Multilingual Plane
        }
        int tail = message.length() - MAX_NESTED_MESSAGE_LENGTH / 2;
        if (Character.isLowSurrogate(message.charAt(tail))) {
            tail++;
        }
        return message.substring(0, head) + " ... (" + (tail - head) + " characters left out) ... "
                + message.substring(tail);
    }

    /**
     * Checks that the second codec of a pair did not replace what the first one wrote.
     *
     * @param ops    the dynamic operations of both values, must not be {@code null}
     * @param first  the result of the first codec, must not be {@code null}
     * @param result the result of the second codec with {@code first} as prefix, must not be {@code null}
     * @param <T>    the type of the dynamic representation
     * @return {@code result}, or an error if the first value is not part of it, never {@code null}
     */
    @NotNull
    private static <T> DataResult<T> requireNothingDropped(@NotNull final DynamicOps<T> ops,
                                                           @NotNull final T first,
                                                           @NotNull final T result) {
        if (result == first || first.equals(ops.empty()) || (ops.isMap(first) && ops.isMap(result))) {
            return DataResult.success(result);
        }
        return DataResult.error("Both elements of a pair must be written into the same object, but the first is "
                + ValueText.kindOf(ops, first) + " and the second is " + ValueText.kindOf(ops, result));
    }

    /**
     * Creates an integer codec with bounds checking.
     *
     * <p>The resulting codec validates that integer values fall within the
     * specified range (inclusive on both ends). Values outside the range cause encoding and decoding to fail with an
     * error message.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * // Create a codec for age (0-150)
     * Codec<Integer> ageCodec = Codecs.intRange(0, 150);
     *
     * // Valid value
     * DataResult<JsonElement> valid = ageCodec.encodeStart(GsonOps.INSTANCE, 25);
     * // Result: success(25)
     *
     * // Invalid value
     * DataResult<JsonElement> invalid = ageCodec.encodeStart(GsonOps.INSTANCE, -5);
     * // Result: error("Value outside of range [0, 150]")
     * }</pre>
     *
     * @param min the minimum allowed value (inclusive)
     * @param max the maximum allowed value (inclusive)
     * @return a new bounded integer codec, never {@code null}
     * @see #INT
     */
    @NotNull
    public static Codec<Integer> intRange(final int min,
                                          final int max) {
        return INT.flatXmap(
                value -> {
                    if (value < min || value > max) {
                        return DataResult.error("Value outside of range [" + min + ", " + max + "]");
                    }
                    return DataResult.success(value);
                },
                value -> {
                    if (value < min || value > max) {
                        return DataResult.error("Value outside of range [" + min + ", " + max + "]");
                    }
                    return DataResult.success(value);
                }
        );
    }

    /**
     * Creates a float codec with bounds checking.
     *
     * <p>The resulting codec validates that float values fall within the
     * specified range (inclusive on both ends). Values outside the range and {@code NaN} cause encoding and decoding to
     * fail with an error message.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * // Create a codec for percentage (0.0 - 1.0)
     * Codec<Float> percentageCodec = Codecs.floatRange(0.0f, 1.0f);
     *
     * // Valid value
     * DataResult<JsonElement> valid = percentageCodec.encodeStart(GsonOps.INSTANCE, 0.5f);
     *
     * // Invalid value
     * DataResult<JsonElement> invalid = percentageCodec.encodeStart(GsonOps.INSTANCE, 1.5f);
     * // Result: error("Value outside of range [0.0, 1.0]")
     * }</pre>
     *
     * @param min the minimum allowed value (inclusive)
     * @param max the maximum allowed value (inclusive)
     * @return a new bounded float codec, never {@code null}
     * @see #FLOAT
     */
    @NotNull
    public static Codec<Float> floatRange(final float min,
                                          final float max) {
        return FLOAT.flatXmap(
                value -> {
                    if (!(value >= min && value <= max)) {
                        return DataResult.error("Value outside of range [" + min + ", " + max + "]");
                    }
                    return DataResult.success(value);
                },
                value -> {
                    if (!(value >= min && value <= max)) {
                        return DataResult.error("Value outside of range [" + min + ", " + max + "]");
                    }
                    return DataResult.success(value);
                }
        );
    }

    /**
     * Creates a double codec with bounds checking.
     *
     * <p>The resulting codec validates that double values fall within the
     * specified range (inclusive on both ends). Values outside the range and {@code NaN} cause encoding and decoding to
     * fail with an error message.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * // Create a codec for latitude (-90.0 to 90.0)
     * Codec<Double> latitudeCodec = Codecs.doubleRange(-90.0, 90.0);
     *
     * // Valid value
     * DataResult<JsonElement> valid = latitudeCodec.encodeStart(GsonOps.INSTANCE, 51.5074);
     *
     * // Invalid value
     * DataResult<JsonElement> invalid = latitudeCodec.encodeStart(GsonOps.INSTANCE, 100.0);
     * // Result: error("Value outside of range [-90.0, 90.0]")
     * }</pre>
     *
     * @param min the minimum allowed value (inclusive)
     * @param max the maximum allowed value (inclusive)
     * @return a new bounded double codec, never {@code null}
     * @see #DOUBLE
     */
    @NotNull
    public static Codec<Double> doubleRange(final double min,
                                            final double max) {
        return DOUBLE.flatXmap(
                value -> {
                    if (!(value >= min && value <= max)) {
                        return DataResult.error("Value outside of range [" + min + ", " + max + "]");
                    }
                    return DataResult.success(value);
                },
                value -> {
                    if (!(value >= min && value <= max)) {
                        return DataResult.error("Value outside of range [" + min + ", " + max + "]");
                    }
                    return DataResult.success(value);
                }
        );
    }

    /**
     * Creates a string codec that only accepts non-empty strings.
     *
     * <p>The resulting codec validates that string values are not empty.
     * Empty strings cause encoding and decoding to fail with an error message.</p>
     *
     * <h4>Usage Example</h4>
     * <pre>{@code
     * // Create a non-empty string codec
     * Codec<String> nameCodec = Codecs.nonEmptyString();
     *
     * // Valid value
     * DataResult<JsonElement> valid = nameCodec.encodeStart(GsonOps.INSTANCE, "Alice");
     * // Result: success("Alice")
     *
     * // Invalid value
     * DataResult<JsonElement> invalid = nameCodec.encodeStart(GsonOps.INSTANCE, "");
     * // Result: error("String cannot be empty")
     * }</pre>
     *
     * @return a new non-empty string codec, never {@code null}
     * @see #STRING
     */
    @NotNull
    public static Codec<String> nonEmptyString() {
        return STRING.flatXmap(
                value -> value.isEmpty()
                        ? DataResult.error("String cannot be empty")
                        : DataResult.success(value),
                value -> value.isEmpty()
                        ? DataResult.error("String cannot be empty")
                        : DataResult.success(value)
        );
    }
}
