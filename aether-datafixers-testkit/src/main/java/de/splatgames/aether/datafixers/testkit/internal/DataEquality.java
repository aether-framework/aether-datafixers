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

package de.splatgames.aether.datafixers.testkit.internal;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * The one rule by which the testkit compares data: two values are equal if they hold the same data, whatever format
 * and whatever Java number class holds it.
 *
 * <p>The rule, which {@code DynamicAssert}, {@code DataFixTester}, {@code MigrationTester},
 * {@code DataResultAssert} and {@code TypedAssert} share:</p>
 * <ul>
 *   <li>A map equals a map with the same keys, in any order, whose values are equal by this rule. A key counts as
 *       the format reads it: SnakeYAML reads the key {@code 1} as the text {@code "1"}.</li>
 *   <li>A list equals a list of the same length whose entries are equal in the same order.</li>
 *   <li>A number equals a number of the same value, compared exactly as a {@link BigDecimal}: {@code 5},
 *       {@code 5L}, {@code 5.0}, {@code (short) 5} and {@code new BigDecimal("5.00")} are equal; {@code 1} and
 *       {@code 1.000001} are not, nor are two {@code long} values above 2<sup>53</sup> that differ by one. A
 *       {@code float} or {@code double} counts with its shortest decimal text, the digits a format writes for it, so
 *       {@code 0.1f} equals {@code 0.1}. {@code -0.0} equals {@code 0.0}. NaN equals NaN, positive infinity equals
 *       positive infinity and negative infinity equals negative infinity; none of the three equals any other
 *       number.</li>
 *   <li>A text equals the same text, a boolean the same boolean. A text never equals a number or a boolean:
 *       {@code "5"} is not {@code 5}, and {@code true} is not {@code 1}.</li>
 *   <li>A value of any other kind, such as an empty value, equals a value for which {@link Object#equals} holds.</li>
 * </ul>
 *
 * <p>This class is no API: it can change in every release.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class DataEquality {

    /**
     * The kinds of value the rule tells apart.
     */
    private enum Kind {
        MAP, LIST, NUMBER, BOOLEAN, STRING, OTHER
    }

    private DataEquality() {
        // Static methods only
    }

    /**
     * Checks whether two dynamic values hold the same data.
     *
     * @param actual   the value to check; must not be {@code null}
     * @param expected the expected value; must not be {@code null}
     * @param <A>      the value type of the actual value
     * @param <B>      the value type of the expected value
     * @return {@code true} if both hold the same data by the rule of this class
     * @throws NullPointerException if an argument is {@code null}
     */
    public static <A, B> boolean equal(@NotNull final Dynamic<A> actual, @NotNull final Dynamic<B> expected) {
        return firstDifference(actual, expected) == null;
    }

    /**
     * Finds the first place where two dynamic values differ.
     *
     * <p>The text names the place as a path ({@code at 'items[2].count'}, {@code at the root}) and both values,
     * for example {@code at 'level': expected 5 but was 6}.</p>
     *
     * @param actual   the value to check; must not be {@code null}
     * @param expected the expected value; must not be {@code null}
     * @param <A>      the value type of the actual value
     * @param <B>      the value type of the expected value
     * @return a text naming the first difference, or {@code null} if both hold the same data
     * @throws NullPointerException if an argument is {@code null}
     */
    @Nullable
    public static <A, B> String firstDifference(@NotNull final Dynamic<A> actual,
                                                @NotNull final Dynamic<B> expected) {
        Preconditions.checkNotNull(actual, "actual must not be null");
        Preconditions.checkNotNull(expected, "expected must not be null");
        return difference(actual.ops(), actual.value(), expected.ops(), expected.value(), "");
    }

    /**
     * Checks whether two objects are equal, comparing two {@link Dynamic} values by their data.
     *
     * @param actual   the object to check, may be {@code null}
     * @param expected the expected object, may be {@code null}
     * @return {@code true} if both are dynamic values with the same data, or if {@link Objects#equals} holds
     */
    public static boolean sameValue(@Nullable final Object actual, @Nullable final Object expected) {
        if (actual instanceof Dynamic<?> actualDynamic && expected instanceof Dynamic<?> expectedDynamic) {
            return equal(actualDynamic, expectedDynamic);
        }
        return Objects.equals(actual, expected);
    }

    /**
     * Compares two numbers by value, exactly.
     *
     * @param actual   the number to check; must not be {@code null}
     * @param expected the expected number; must not be {@code null}
     * @return {@code true} if both have the same value by the rule of this class
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean sameNumber(@NotNull final Number actual, @NotNull final Number expected) {
        Preconditions.checkNotNull(actual, "actual must not be null");
        Preconditions.checkNotNull(expected, "expected must not be null");
        final BigDecimal left = decimal(actual);
        final BigDecimal right = decimal(expected);
        if (left != null && right != null) {
            return left.compareTo(right) == 0;
        }
        // NaN and the infinities: Double.compare puts NaN equal to NaN and keeps the sign of an infinity
        return left == null && right == null && Double.compare(actual.doubleValue(), expected.doubleValue()) == 0;
    }

    /**
     * Returns the exact decimal value of a number.
     *
     * @param number the number
     * @return the value, or {@code null} for NaN and the infinities
     */
    @Nullable
    private static BigDecimal decimal(@NotNull final Number number) {
        if (number instanceof BigDecimal decimal) {
            return decimal;
        }
        if (number instanceof BigInteger integer) {
            return new BigDecimal(integer);
        }
        if (number instanceof Long || number instanceof Integer || number instanceof Short || number instanceof Byte
                || number instanceof AtomicLong || number instanceof AtomicInteger) {
            return BigDecimal.valueOf(number.longValue());
        }
        if ((number instanceof Double || number instanceof Float) && !Double.isFinite(number.doubleValue())) {
            return null;
        }
        try {
            // The shortest decimal text of a double or float, or the text of a parsed number such as Gson's
            return new BigDecimal(number.toString());
        } catch (final NumberFormatException e) {
            final double value = number.doubleValue();
            return Double.isFinite(value) ? BigDecimal.valueOf(value) : null;
        }
    }

    /**
     * Finds the first difference below a path.
     *
     * @param actualOps     the format of the actual value
     * @param actual        the actual value
     * @param expectedOps   the format of the expected value
     * @param expected      the expected value
     * @param path          the path of both values, empty for the root
     * @param <A>           the value type of the actual value
     * @param <B>           the value type of the expected value
     * @return the text of the first difference, or {@code null} if there is none
     */
    @Nullable
    private static <A, B> String difference(@NotNull final DynamicOps<A> actualOps, @NotNull final A actual,
                                            @NotNull final DynamicOps<B> expectedOps, @NotNull final B expected,
                                            @NotNull final String path) {
        final Kind actualKind = kind(actualOps, actual);
        final Kind expectedKind = kind(expectedOps, expected);
        if (actualKind != expectedKind) {
            return at(path) + "expected " + describe(expectedOps, expected, expectedKind)
                    + " but was " + describe(actualOps, actual, actualKind);
        }
        return switch (actualKind) {
            case MAP -> mapDifference(actualOps, actual, expectedOps, expected, path);
            case LIST -> listDifference(actualOps, actual, expectedOps, expected, path);
            case NUMBER -> sameNumber(number(actualOps, actual), number(expectedOps, expected))
                    ? null : scalarDifference(actualOps, actual, expectedOps, expected, actualKind, path);
            case BOOLEAN -> Objects.equals(actualOps.getBooleanValue(actual).result().orElse(null),
                    expectedOps.getBooleanValue(expected).result().orElse(null))
                    ? null : scalarDifference(actualOps, actual, expectedOps, expected, actualKind, path);
            case STRING -> Objects.equals(actualOps.getStringValue(actual).result().orElse(null),
                    expectedOps.getStringValue(expected).result().orElse(null))
                    ? null : scalarDifference(actualOps, actual, expectedOps, expected, actualKind, path);
            case OTHER -> Objects.equals(actual, expected)
                    ? null : scalarDifference(actualOps, actual, expectedOps, expected, actualKind, path);
        };
    }

    @NotNull
    private static <A, B> String scalarDifference(@NotNull final DynamicOps<A> actualOps, @NotNull final A actual,
                                                  @NotNull final DynamicOps<B> expectedOps, @NotNull final B expected,
                                                  @NotNull final Kind kind, @NotNull final String path) {
        return at(path) + "expected " + describe(expectedOps, expected, kind)
                + " but was " + describe(actualOps, actual, kind);
    }

    @Nullable
    private static <A, B> String listDifference(@NotNull final DynamicOps<A> actualOps, @NotNull final A actual,
                                                @NotNull final DynamicOps<B> expectedOps, @NotNull final B expected,
                                                @NotNull final String path) {
        final List<A> actualItems = items(actualOps, actual);
        final List<B> expectedItems = items(expectedOps, expected);
        if (actualItems == null || expectedItems == null) {
            return Objects.equals(actual, expected)
                    ? null : scalarDifference(actualOps, actual, expectedOps, expected, Kind.OTHER, path);
        }
        final int common = Math.min(actualItems.size(), expectedItems.size());
        for (int index = 0; index < common; index++) {
            final String found = difference(actualOps, actualItems.get(index), expectedOps,
                    expectedItems.get(index), path + "[" + index + "]");
            if (found != null) {
                return found;
            }
        }
        if (actualItems.size() != expectedItems.size()) {
            return at(path) + "expected " + entries(expectedItems.size()) + " but was "
                    + entries(actualItems.size());
        }
        return null;
    }

    @Nullable
    private static <A, B> String mapDifference(@NotNull final DynamicOps<A> actualOps, @NotNull final A actual,
                                               @NotNull final DynamicOps<B> expectedOps, @NotNull final B expected,
                                               @NotNull final String path) {
        final List<Pair<A, A>> actualEntries = entries(actualOps, actual);
        final List<Pair<B, B>> expectedEntries = entries(expectedOps, expected);
        if (actualEntries == null || expectedEntries == null) {
            // A map the format cannot read as entries, such as a YAML map with the keys 1 and "1"
            return Objects.equals(actual, expected)
                    ? null : scalarDifference(actualOps, actual, expectedOps, expected, Kind.OTHER, path);
        }
        final Map<String, A> actualByName = byName(actualOps, actualEntries);
        final Map<String, B> expectedByName = byName(expectedOps, expectedEntries);
        if (actualByName != null && expectedByName != null) {
            for (final Map.Entry<String, B> entry : expectedByName.entrySet()) {
                final String childPath = path.isEmpty() ? entry.getKey() : path + "." + entry.getKey();
                final A value = actualByName.get(entry.getKey());
                if (value == null) {
                    return at(path) + "field '" + entry.getKey() + "' is missing";
                }
                final String found = difference(actualOps, value, expectedOps, entry.getValue(), childPath);
                if (found != null) {
                    return found;
                }
            }
            for (final String key : actualByName.keySet()) {
                if (!expectedByName.containsKey(key)) {
                    return at(path) + "unexpected field '" + key + "'";
                }
            }
            return null;
        }
        return mixedKeyDifference(actualOps, actualEntries, expectedOps, expectedEntries, path);
    }

    /**
     * Compares two maps whose keys are not all texts, such as a YAML map with number keys.
     */
    @Nullable
    private static <A, B> String mixedKeyDifference(@NotNull final DynamicOps<A> actualOps,
                                                    @NotNull final List<Pair<A, A>> actualEntries,
                                                    @NotNull final DynamicOps<B> expectedOps,
                                                    @NotNull final List<Pair<B, B>> expectedEntries,
                                                    @NotNull final String path) {
        final List<Pair<A, A>> unmatched = new ArrayList<>(actualEntries);
        for (final Pair<B, B> entry : expectedEntries) {
            final B key = Objects.requireNonNull(entry.first(), "map entry key");
            final String keyText = describe(expectedOps, key, kind(expectedOps, key));
            Pair<A, A> match = null;
            for (final Pair<A, A> candidate : unmatched) {
                if (difference(actualOps, Objects.requireNonNull(candidate.first(), "map entry key"),
                        expectedOps, key, path) == null) {
                    match = candidate;
                    break;
                }
            }
            if (match == null) {
                return at(path) + "key " + keyText + " is missing";
            }
            unmatched.remove(match);
            final String found = difference(actualOps, Objects.requireNonNull(match.second(), "map entry value"),
                    expectedOps, Objects.requireNonNull(entry.second(), "map entry value"),
                    path + "{" + keyText + "}");
            if (found != null) {
                return found;
            }
        }
        if (!unmatched.isEmpty()) {
            final A key = Objects.requireNonNull(unmatched.get(0).first(), "map entry key");
            return at(path) + "unexpected key " + describe(actualOps, key, kind(actualOps, key));
        }
        return null;
    }

    /**
     * Returns the entries of a map by the text of their keys.
     *
     * @return the values by key, or {@code null} if a key is no text
     */
    @Nullable
    private static <T> Map<String, T> byName(@NotNull final DynamicOps<T> ops,
                                             @NotNull final List<Pair<T, T>> entries) {
        final Map<String, T> result = new LinkedHashMap<>();
        for (final Pair<T, T> entry : entries) {
            final T key = Objects.requireNonNull(entry.first(), "map entry key");
            if (kind(ops, key) != Kind.STRING) {
                return null;
            }
            result.put(ops.getStringValue(key).result().orElseThrow(),
                    Objects.requireNonNull(entry.second(), "map entry value"));
        }
        return result;
    }

    /**
     * Returns the entries of a map, keys as the format reads them (SnakeYAML reads the key {@code 1} as the text
     * {@code "1"}).
     *
     * @return the entries, or {@code null} if the format cannot read them
     */
    @Nullable
    private static <T> List<Pair<T, T>> entries(@NotNull final DynamicOps<T> ops, @NotNull final T map) {
        return ops.getMapEntries(map).result().map(stream -> stream.collect(Collectors.toList())).orElse(null);
    }

    /**
     * Returns the entries of a list.
     *
     * @return the entries, or {@code null} if the format cannot read them
     */
    @Nullable
    private static <T> List<T> items(@NotNull final DynamicOps<T> ops, @NotNull final T list) {
        return ops.getList(list).result().map(stream -> stream.collect(Collectors.toList())).orElse(null);
    }

    @NotNull
    private static <T> Number number(@NotNull final DynamicOps<T> ops, @NotNull final T value) {
        return ops.getNumberValue(value).result().orElseThrow();
    }

    @NotNull
    private static <T> Kind kind(@NotNull final DynamicOps<T> ops, @NotNull final T value) {
        if (ops.isMap(value)) {
            return Kind.MAP;
        }
        if (ops.isList(value)) {
            return Kind.LIST;
        }
        if (ops.isNumber(value)) {
            return Kind.NUMBER;
        }
        if (ops.isBoolean(value)) {
            return Kind.BOOLEAN;
        }
        if (ops.isString(value)) {
            return Kind.STRING;
        }
        return Kind.OTHER;
    }

    @NotNull
    private static <T> String describe(@NotNull final DynamicOps<T> ops, @NotNull final T value,
                                       @NotNull final Kind kind) {
        return switch (kind) {
            case MAP -> "a map";
            case LIST -> {
                final List<T> items = items(ops, value);
                yield items == null ? "a list " + value : "a list of " + entries(items.size());
            }
            case NUMBER -> "the number " + number(ops, value);
            case BOOLEAN -> "the boolean " + ops.getBooleanValue(value).result().orElse(null);
            case STRING -> "the text \"" + ops.getStringValue(value).result().orElse(null) + "\"";
            case OTHER -> "the value " + value;
        };
    }

    @NotNull
    private static String entries(final int count) {
        return count == 1 ? "1 entry" : count + " entries";
    }

    @NotNull
    private static String at(@NotNull final String path) {
        return path.isEmpty() ? "at the root: " : "at '" + path + "': ";
    }
}
