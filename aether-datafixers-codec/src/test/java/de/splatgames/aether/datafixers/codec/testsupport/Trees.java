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

package de.splatgames.aether.datafixers.codec.testsupport;

import com.fasterxml.jackson.databind.node.MissingNode;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * A format-neutral model of a tree, and the way between it and the tree of each {@link DynamicOps}.
 *
 * <p>The model uses plain Java values: {@link #NULL}, {@link Boolean}, {@link String}, the {@link Number} classes,
 * {@link List} and {@link LinkedHashMap} with text keys. {@link #build} creates the tree with the methods of an
 * adapter, {@link #read} reads it back with its methods only, and {@link #mismatch} compares two models the way the
 * documentation of {@code DynamicOps#convertTo} promises: same structure, same field order, numbers with the same
 * value, and a whole number stays whole.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class Trees {

    /** The null of the model. */
    @NotNull
    public static final Object NULL = new Object() {
        @NotNull
        @Override
        public String toString() {
            return "null";
        }
    };

    private Trees() {
        // Static methods only
    }

    /**
     * Builds the tree of a model with the creation methods of an adapter.
     *
     * @param ops   the adapter
     * @param model the model
     * @param <T>   the tree type
     * @return the tree, never {@code null}
     */
    @NotNull
    public static <T> T build(@NotNull final DynamicOps<T> ops, @NotNull final Object model) {
        if (model == NULL) {
            return ops.empty();
        }
        if (model instanceof Boolean bool) {
            return ops.createBoolean(bool);
        }
        if (model instanceof String text) {
            return ops.createString(text);
        }
        if (model instanceof Integer number) {
            return ops.createInt(number);
        }
        if (model instanceof Long number) {
            return ops.createLong(number);
        }
        if (model instanceof Short number) {
            return ops.createShort(number);
        }
        if (model instanceof Byte number) {
            return ops.createByte(number);
        }
        if (model instanceof Float number) {
            return ops.createFloat(number);
        }
        if (model instanceof Double number) {
            return ops.createDouble(number);
        }
        if (model instanceof Number number) {
            return ops.createNumeric(number);
        }
        if (model instanceof List<?> list) {
            return ops.createList(list.stream().map(element -> build(ops, element)));
        }
        if (model instanceof Map<?, ?> map) {
            return ops.createMap(map.entrySet().stream().map(entry -> Pair.of(
                    ops.createString((String) entry.getKey()), build(ops, entry.getValue()))));
        }
        throw new IllegalArgumentException("No model value: " + model.getClass().getName());
    }

    /**
     * Reads a tree back into a model, with the reading methods of the adapter only.
     *
     * @param ops  the adapter
     * @param tree the tree
     * @param <T>  the tree type
     * @return the model, never {@code null}
     * @throws AssertionError if the tree has a value that the adapter reports as no known kind, or a key that is no
     *                        text
     */
    @NotNull
    public static <T> Object read(@NotNull final DynamicOps<T> ops, @NotNull final T tree) {
        if (ops.isBoolean(tree)) {
            return orFail(ops.getBooleanValue(tree), tree);
        }
        if (ops.isNumber(tree)) {
            return orFail(ops.getNumberValue(tree), tree);
        }
        if (ops.isString(tree)) {
            return orFail(ops.getStringValue(tree), tree);
        }
        if (ops.isList(tree)) {
            return orFail(ops.getList(tree), tree).map(element -> read(ops, element))
                    .collect(Collectors.toCollection(ArrayList::new));
        }
        if (ops.isMap(tree)) {
            final Map<String, Object> map = new LinkedHashMap<>();
            orFail(ops.getMapEntries(tree), tree).forEach(entry -> {
                final T key = entry.first();
                final T value = entry.second();
                if (key == null || value == null) {
                    throw new AssertionError(ops + " gave a map entry with a Java null: " + tree);
                }
                final String name = orFail(ops.getStringValue(key), key);
                if (map.put(name, read(ops, value)) != null) {
                    throw new AssertionError(ops + " gave the key \"" + name + "\" twice: " + tree);
                }
            });
            return map;
        }
        if (ops.empty().equals(tree) || tree instanceof MissingNode) {
            return NULL; // convertTo documents a missing Jackson node as null
        }
        throw new AssertionError(ops + " reports no kind for " + tree + " (" + tree.getClass().getName() + ")");
    }

    @NotNull
    private static <R> R orFail(@NotNull final DataResult<R> result, @NotNull final Object tree) {
        return result.result().orElseThrow(() -> new AssertionError(
                "is-method and get-method disagree for " + tree + ": " + result.error().orElse("?")));
    }

    /**
     * Returns the model without the map entries whose value is null, at every depth, as TOML stores it.
     *
     * @param model the model
     * @return a new model, never {@code null}
     */
    @NotNull
    public static Object withoutNullFields(@NotNull final Object model) {
        if (model instanceof List<?> list) {
            final List<Object> copy = new ArrayList<>(list.size());
            for (final Object element : list) {
                copy.add(withoutNullFields(element));
            }
            return copy;
        }
        if (model instanceof Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getValue() != NULL) {
                    copy.put((String) entry.getKey(), withoutNullFields(entry.getValue()));
                }
            }
            return copy;
        }
        return model;
    }

    /**
     * Tells whether a list somewhere in the model has a null entry, which TOML cannot hold.
     *
     * @param model the model
     * @return whether such a null exists
     */
    public static boolean hasNullInList(@NotNull final Object model) {
        if (model instanceof List<?> list) {
            for (final Object element : list) {
                if (element == NULL || hasNullInList(element)) {
                    return true;
                }
            }
            return false;
        }
        if (model instanceof Map<?, ?> map) {
            for (final Object value : map.values()) {
                if (hasNullInList(value)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Tells whether the model has a number whose text no {@link BigDecimal} can hold, such as a Gson number with an
     * exponent beyond the range of {@code int}; {@code convertTo} rejects it.
     *
     * @param model the model
     * @return whether such a number exists
     */
    public static boolean hasNumberWithoutDecimal(@NotNull final Object model) {
        if (model instanceof Number number) {
            if (number instanceof Double || number instanceof Float) {
                return false;
            }
            try {
                new BigDecimal(number.toString());
                return false;
            } catch (final NumberFormatException e) {
                return true;
            }
        }
        if (model instanceof List<?> list) {
            return list.stream().anyMatch(Trees::hasNumberWithoutDecimal);
        }
        if (model instanceof Map<?, ?> map) {
            return map.values().stream().anyMatch(Trees::hasNumberWithoutDecimal);
        }
        return false;
    }

    /**
     * Returns what a format makes of a model that is built in memory or converted into it.
     *
     * @param format the format
     * @param model  the model
     * @return the expected model, never {@code null}
     */
    @NotNull
    public static Object expectedIn(@NotNull final Format format, @NotNull final Object model) {
        return format.hasNull() ? model : withoutNullFields(model);
    }

    /**
     * Compares two models and describes the first difference.
     *
     * @param expected the expected model
     * @param actual   the actual model
     * @return {@code null} if both are equivalent, otherwise the path and the two values
     */
    @Nullable
    public static String mismatch(@NotNull final Object expected, @NotNull final Object actual) {
        return mismatch("$", expected, actual);
    }

    @Nullable
    private static String mismatch(@NotNull final String path, @NotNull final Object expected,
                                   @NotNull final Object actual) {
        if (expected instanceof Number left && actual instanceof Number right) {
            return sameNumber(left, right) ? null : differs(path, expected, actual);
        }
        if (expected instanceof List<?> left && actual instanceof List<?> right) {
            if (left.size() != right.size()) {
                return path + ": list of " + left.size() + " expected, but " + right.size() + " entries: " + actual;
            }
            for (int i = 0; i < left.size(); i++) {
                final String inner = mismatch(path + "[" + i + "]", left.get(i), right.get(i));
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        if (expected instanceof Map<?, ?> left && actual instanceof Map<?, ?> right) {
            if (!List.copyOf(left.keySet()).equals(List.copyOf(right.keySet()))) {
                return path + ": keys " + left.keySet() + " expected in this order, but " + right.keySet();
            }
            final Iterator<?> values = right.values().iterator();
            for (final Map.Entry<?, ?> entry : left.entrySet()) {
                final String inner = mismatch(path + "." + entry.getKey(), entry.getValue(), values.next());
                if (inner != null) {
                    return inner;
                }
            }
            return null;
        }
        return expected.equals(actual) ? null : differs(path, expected, actual);
    }

    @NotNull
    private static String differs(@NotNull final String path, @NotNull final Object expected,
                                  @NotNull final Object actual) {
        return path + ": expected " + describe(expected) + " but was " + describe(actual);
    }

    @NotNull
    private static String describe(@NotNull final Object value) {
        return value instanceof String ? "\"" + value + "\" (String)" : value + " (" + value.getClass().getSimpleName()
                + ")";
    }

    /**
     * Tells whether a number is of a whole kind: {@code Byte}, {@code Short}, {@code Integer}, {@code Long} or
     * {@code BigInteger}, or of another class, such as the lazily parsed number of Gson, whose text has no point
     * and no exponent.
     *
     * @param number the number
     * @return whether it is whole
     */
    public static boolean isWhole(@NotNull final Number number) {
        if (number instanceof Byte || number instanceof Short || number instanceof Integer
                || number instanceof Long || number instanceof BigInteger) {
            return true;
        }
        if (number instanceof Float || number instanceof Double || number instanceof BigDecimal) {
            return false;
        }
        final String text = number.toString();
        return text.indexOf('.') < 0 && text.indexOf('e') < 0 && text.indexOf('E') < 0;
    }

    /**
     * Compares two numbers by kind (whole or decimal) and by value; NaN equals NaN, and {@code -0.0} differs
     * from {@code 0.0}. A {@code float} or {@code double} stands for the decimal of its shortest text, as
     * {@code Double.toString} gives it, so {@code 9E+188} and the {@code double} {@code 9.0E188} are the same.
     *
     * @param expected the expected number
     * @param actual   the actual number
     * @return whether both are the same number
     */
    public static boolean sameNumber(@NotNull final Number expected, @NotNull final Number actual) {
        if (expected.getClass() == actual.getClass() && expected.toString().equals(actual.toString())) {
            return true;
        }
        if (isWhole(expected) != isWhole(actual)) {
            return false;
        }
        if (isWhole(expected)) {
            return new BigInteger(expected.toString()).equals(new BigInteger(actual.toString()));
        }
        final boolean binaryLeft = expected instanceof Float || expected instanceof Double;
        final boolean binaryRight = actual instanceof Float || actual instanceof Double;
        if (binaryLeft && special(expected.doubleValue()) || binaryRight && special(actual.doubleValue())) {
            return Double.toString(expected.doubleValue()).equals(Double.toString(actual.doubleValue()));
        }
        return exact(expected).compareTo(exact(actual)) == 0;
    }

    private static boolean special(final double value) {
        return !Double.isFinite(value) || value == 0.0;
    }

    @NotNull
    private static BigDecimal exact(@NotNull final Number number) {
        if (number instanceof BigDecimal decimal) {
            return decimal;
        }
        return new BigDecimal(number.toString()); // For Float and Double the shortest text of the value
    }
}
