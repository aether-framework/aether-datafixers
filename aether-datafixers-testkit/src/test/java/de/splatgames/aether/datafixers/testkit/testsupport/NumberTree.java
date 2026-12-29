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

package de.splatgames.aether.datafixers.testkit.testsupport;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * A seeded generator of data trees full of numbers, and a builder that writes each number of such a tree with a
 * randomly chosen Java number class that holds its value exactly: {@code 5} may become an {@code int}, a {@code long},
 * a {@code short}, a {@code double}, a {@link BigInteger} or {@code new BigDecimal("5.000")}.
 *
 * <p>A tree is made of {@link LinkedHashMap} (object, keys in order), {@link List}, {@link String}, {@link Boolean},
 * {@link BigDecimal} (a finite number) and {@link Special} (NaN, an infinity or {@code -0.0}).</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class NumberTree {

    private static final List<String> KEYS = List.of("n", "level", "x", "y", "größe", "名前", "id", "price", "big", "z");

    private static final List<String> FIXED = List.of(
            "0", "1", "-1", "5", "100", "127", "-128", "32767", "-32768", "2147483647", "-2147483648",
            "2147483648", "9223372036854775807", "-9223372036854775808", "9223372036854775808",
            "9007199254740992", "9007199254740993", "-9007199254740993", "0.1", "0.5", "-0.25", "1.000001", "12.5",
            "3.14159", "1e308", "-1e308", "4.9e-324", "1.7976931348623157e308", "123456789012345678901234567890",
            "0.000000000000000000000000000001", "-98765432109876543210.0123456789");

    private final SplittableRandom random;

    /**
     * A value without a decimal value, or the negative zero of a {@code double}.
     *
     * @param value the {@code double} value: NaN, an infinity or {@code -0.0}
     * @author Erik Pförtner
     * @since 1.0.0
     */
    public record Special(double value) {

        /**
         * Returns the value as Java writes it.
         *
         * @return the text, never {@code null}
         */
        @Override
        @NotNull
        public String toString() {
            return Double.toString(this.value);
        }
    }

    /**
     * Creates a generator for a seed.
     *
     * @param seed the seed
     */
    public NumberTree(final long seed) {
        this.random = new SplittableRandom(seed);
    }

    /**
     * Returns the random source.
     *
     * @return the random source, never {@code null}
     */
    @NotNull
    public SplittableRandom random() {
        return this.random;
    }

    /**
     * Generates an object of up to six fields, nested at most four levels; at least one field holds a finite number.
     *
     * @return a new object, never {@code null}
     */
    @NotNull
    public Map<String, Object> object() {
        final Map<String, Object> result = this.object(0);
        if (finiteNumberPaths(result).isEmpty()) {
            result.put("n", this.decimal());
        }
        return result;
    }

    @NotNull
    private Map<String, Object> object(final int depth) {
        final List<String> keys = new ArrayList<>(KEYS);
        Collections.shuffle(keys, new Random(this.random.nextLong()));
        final int count = this.random.nextInt(7);
        final Map<String, Object> fields = new LinkedHashMap<>();
        for (int index = 0; index < count; index++) {
            fields.put(keys.get(index), this.node(depth + 1));
        }
        return fields;
    }

    @NotNull
    private Object node(final int depth) {
        final int pick = this.random.nextInt(10);
        if (depth < 4 && pick == 0) {
            return this.object(depth);
        }
        if (depth < 4 && pick == 1) {
            final List<Object> items = new ArrayList<>();
            final int count = this.random.nextInt(5);
            for (int index = 0; index < count; index++) {
                items.add(this.random.nextInt(4) == 0 ? this.node(depth + 1) : this.number());
            }
            return items;
        }
        return switch (pick) {
            case 2 -> new String[] {"5", "", "abc", "1.0", "NaN"}[this.random.nextInt(5)];
            case 3 -> this.random.nextBoolean();
            default -> this.number();
        };
    }

    @NotNull
    private Object number() {
        if (this.random.nextInt(12) == 0) {
            return new Special(new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.0}
                    [this.random.nextInt(4)]);
        }
        return this.decimal();
    }

    /**
     * Generates a finite number: a fixed edge value, a small integer, a long, or a decimal with a few digits.
     *
     * @return a new number, never {@code null}
     */
    @NotNull
    public BigDecimal decimal() {
        return switch (this.random.nextInt(4)) {
            case 0 -> new BigDecimal(FIXED.get(this.random.nextInt(FIXED.size())));
            case 1 -> BigDecimal.valueOf(this.random.nextInt(-1000, 1000));
            case 2 -> BigDecimal.valueOf(this.random.nextLong());
            default -> BigDecimal.valueOf(this.random.nextLong(-1_000_000, 1_000_000), this.random.nextInt(1, 7));
        };
    }

    /**
     * Builds a tree in a format, writing each number with a random Java class that holds its value exactly.
     *
     * @param ops  the format
     * @param tree the tree
     * @param <T>  the value type of the format
     * @return the tree as a dynamic value, never {@code null}
     */
    @NotNull
    public <T> Dynamic<T> dynamic(@NotNull final DynamicOps<T> ops, @NotNull final Object tree) {
        return new Dynamic<>(ops, this.build(ops, tree));
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private <T> T build(@NotNull final DynamicOps<T> ops, @NotNull final Object node) {
        if (node instanceof Map<?, ?> map) {
            T result = ops.emptyMap();
            for (final Map.Entry<String, Object> entry : ((Map<String, Object>) map).entrySet()) {
                result = ops.set(result, entry.getKey(), this.build(ops, entry.getValue()));
            }
            return result;
        }
        if (node instanceof List<?> list) {
            final List<T> items = new ArrayList<>();
            for (final Object item : list) {
                items.add(this.build(ops, item));
            }
            return ops.createList(items.stream());
        }
        if (node instanceof String text) {
            return ops.createString(text);
        }
        if (node instanceof Boolean bool) {
            return ops.createBoolean(bool);
        }
        if (node instanceof Special special) {
            return this.random.nextBoolean() || Double.isNaN(special.value())
                    ? ops.createDouble(special.value()) : ops.createFloat((float) special.value());
        }
        return this.write(ops, (BigDecimal) node);
    }

    /**
     * Writes a number with a random Java class that holds its value exactly.
     *
     * @param ops   the format
     * @param value the number
     * @param <T>   the value type of the format
     * @return the number in the format, never {@code null}
     */
    @NotNull
    public <T> T write(@NotNull final DynamicOps<T> ops, @NotNull final BigDecimal value) {
        final List<Supplier<T>> kinds = new ArrayList<>();
        kinds.add(() -> ops.createNumeric(value.setScale(Math.max(value.scale(), 0) + this.random.nextInt(4))));
        kinds.add(() -> ops.createNumeric(value));
        final boolean integral = value.stripTrailingZeros().scale() <= 0;
        if (integral) {
            final BigInteger integer = value.toBigIntegerExact();
            kinds.add(() -> ops.createNumeric(integer));
            if (integer.bitLength() < 64) {
                kinds.add(() -> ops.createLong(integer.longValue()));
            }
            if (integer.bitLength() < 32) {
                kinds.add(() -> ops.createInt(integer.intValue()));
            }
            if (integer.bitLength() < 16) {
                kinds.add(() -> ops.createShort(integer.shortValue()));
            }
            if (integer.bitLength() < 8) {
                kinds.add(() -> ops.createByte(integer.byteValue()));
            }
        }
        final double asDouble = value.doubleValue();
        if (Double.isFinite(asDouble) && new BigDecimal(Double.toString(asDouble)).compareTo(value) == 0) {
            kinds.add(() -> ops.createDouble(asDouble));
        }
        final float asFloat = value.floatValue();
        if (Float.isFinite(asFloat) && new BigDecimal(Float.toString(asFloat)).compareTo(value) == 0) {
            kinds.add(() -> ops.createFloat(asFloat));
        }
        if (value.signum() == 0) {
            kinds.add(() -> ops.createDouble(-0.0));
        }
        return kinds.get(this.random.nextInt(kinds.size())).get();
    }

    /**
     * Returns the paths of all finite numbers of a tree, in the notation of the testkit messages
     * ({@code a.b[2]}), with the numbers.
     *
     * @param tree the tree
     * @return the numbers by path, in tree order, never {@code null}
     */
    @NotNull
    public static Map<String, BigDecimal> finiteNumberPaths(@NotNull final Object tree) {
        final Map<String, BigDecimal> result = new LinkedHashMap<>();
        collect(tree, "", result);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static void collect(@NotNull final Object node, @NotNull final String path,
                                @NotNull final Map<String, BigDecimal> out) {
        if (node instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).forEach((key, value) ->
                    collect(value, path.isEmpty() ? key : path + "." + key, out));
        } else if (node instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                collect(list.get(index), path + "[" + index + "]", out);
            }
        } else if (node instanceof BigDecimal decimal) {
            out.put(path, decimal);
        }
    }

    /**
     * Returns a copy of the tree in which the value at a path is replaced.
     *
     * @param tree        the tree
     * @param path        the path, as given by {@link #finiteNumberPaths(Object)}
     * @param replacement the new value
     * @return the changed copy, never {@code null}
     */
    @NotNull
    public static Object replaced(@NotNull final Object tree, @NotNull final String path,
                                  @NotNull final Object replacement) {
        return replace(tree, "", path, replacement);
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private static Object replace(@NotNull final Object node, @NotNull final String here, @NotNull final String path,
                                  @NotNull final Object replacement) {
        if (here.equals(path)) {
            return replacement;
        }
        if (node instanceof Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            ((Map<String, Object>) map).forEach((key, value) ->
                    copy.put(key, replace(value, here.isEmpty() ? key : here + "." + key, path, replacement)));
            return copy;
        }
        if (node instanceof List<?> list) {
            final List<Object> copy = new ArrayList<>();
            for (int index = 0; index < list.size(); index++) {
                copy.add(replace(list.get(index), here + "[" + index + "]", path, replacement));
            }
            return copy;
        }
        return node;
    }

    /**
     * Returns the number with one decimal digit changed to another digit; the result is never equal in value.
     *
     * @param value the number
     * @return the changed number, never {@code null}
     */
    @NotNull
    public BigDecimal changeOneDigit(@NotNull final BigDecimal value) {
        final String text = value.toPlainString();
        final List<Integer> digits = new ArrayList<>();
        for (int index = 0; index < text.length(); index++) {
            if (Character.isDigit(text.charAt(index))) {
                digits.add(index);
            }
        }
        final int at = digits.get(this.random.nextInt(digits.size()));
        final int old = text.charAt(at) - '0';
        final int replacement = (old + 1 + this.random.nextInt(9)) % 10;
        return new BigDecimal(text.substring(0, at) + replacement + text.substring(at + 1));
    }

    /**
     * Returns a readable text of a tree.
     *
     * @param node the tree
     * @return the text, never {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public static String text(@NotNull final Object node) {
        if (node instanceof Map<?, ?> map) {
            return ((Map<String, Object>) map).entrySet().stream()
                    .map(entry -> '"' + entry.getKey() + "\":" + text(entry.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
        }
        if (node instanceof List<?> list) {
            return list.stream().map(NumberTree::text).collect(Collectors.joining(",", "[", "]"));
        }
        if (node instanceof String string) {
            return '"' + string + '"';
        }
        return node instanceof BigDecimal decimal ? decimal.toPlainString() : node.toString();
    }
}
