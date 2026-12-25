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
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.regex.Pattern;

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
