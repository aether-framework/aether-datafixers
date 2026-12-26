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

package de.splatgames.aether.datafixers.cli.testsupport;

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
import java.util.stream.Collectors;

/**
 * A plain Java form of a data tree, to compare trees of different libraries.
 *
 * <p>A <em>raw</em> tree is made of {@link Map} with text keys, {@link List}, {@link String}, {@link Boolean},
 * {@link Number} and {@link Nil#NULL}. A <em>canonical</em> tree is the same, with every number replaced by a
 * {@link Num}, so that {@code 1} as int and {@code 1} as long are equal, but {@code 1} and {@code 1.0} are not.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class Trees {

    private Trees() {
        // Utility class
    }

    /**
     * Builds the tree of the given ops from a raw tree.
     *
     * @param ops the ops of the target tree
     * @param raw the raw tree
     * @param <T> the tree type
     * @return the tree
     */
    @NotNull
    public static <T> T build(@NotNull final DynamicOps<T> ops, @NotNull final Object raw) {
        if (raw instanceof Map<?, ?> map) {
            final List<Pair<T, T>> entries = new ArrayList<>();
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                entries.add(Pair.of(ops.createString((String) entry.getKey()), build(ops, entry.getValue())));
            }
            return ops.createMap(entries.stream());
        }
        if (raw instanceof List<?> list) {
            final List<T> elements = new ArrayList<>();
            for (final Object element : list) {
                elements.add(build(ops, element));
            }
            return ops.createList(elements.stream());
        }
        if (raw instanceof String text) {
            return ops.createString(text);
        }
        if (raw instanceof Boolean flag) {
            return ops.createBoolean(flag);
        }
        if (raw instanceof Integer number) {
            return ops.createInt(number);
        }
        if (raw instanceof Long number) {
            return ops.createLong(number);
        }
        if (raw instanceof Double number) {
            return ops.createDouble(number);
        }
        if (raw instanceof Number number) {
            return ops.createNumeric(number);
        }
        if (raw == Nil.NULL) {
            return ops.empty();
        }
        throw new IllegalArgumentException("Not a raw tree: " + raw);
    }

    /**
     * Turns a raw tree into its canonical form.
     *
     * @param raw the raw tree
     * @return the canonical tree
     */
    @NotNull
    public static Object canonical(@NotNull final Object raw) {
        if (raw instanceof Map<?, ?> map) {
            final Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put((String) key, canonical(value)));
            return result;
        }
        if (raw instanceof List<?> list) {
            return list.stream().map(Trees::canonical).collect(Collectors.toList());
        }
        if (raw instanceof Number number) {
            return Num.of(number);
        }
        return raw;
    }

    /**
     * Reads a tree of the given ops into its canonical form.
     *
     * @param ops  the ops of the tree
     * @param tree the tree
     * @param <T>  the tree type
     * @return the canonical tree
     */
    @NotNull
    public static <T> Object canonical(@NotNull final DynamicOps<T> ops, @NotNull final T tree) {
        if (ops.isMap(tree)) {
            final Map<String, Object> result = new LinkedHashMap<>();
            ops.getMapEntries(tree).result().orElseThrow().forEach(entry -> {
                final T key = Objects.requireNonNull(entry.first(), "key");
                final String name = ops.getStringValue(key).result()
                        .orElseGet(() -> "<key " + canonical(ops, key) + ">");
                result.put(name, canonical(ops, Objects.requireNonNull(entry.second(), "value")));
            });
            return result;
        }
        if (ops.isList(tree)) {
            return ops.getList(tree).result().orElseThrow()
                    .map(element -> canonical(ops, element))
                    .collect(Collectors.toList());
        }
        if (ops.isString(tree)) {
            return ops.getStringValue(tree).result().orElseThrow();
        }
        if (ops.isBoolean(tree)) {
            return ops.getBooleanValue(tree).result().orElseThrow();
        }
        if (ops.isNumber(tree)) {
            return Num.of(ops.getNumberValue(tree).result().orElseThrow());
        }
        return Nil.NULL;
    }

    /**
     * Keys of all maps of a canonical or raw tree, in order, to see whether an order was kept.
     *
     * @param tree the tree
     * @return the keys, depth first
     */
    @NotNull
    public static List<String> keyOrder(@NotNull final Object tree) {
        final List<String> keys = new ArrayList<>();
        collectKeys(tree, keys);
        return keys;
    }

    private static void collectKeys(@NotNull final Object tree, @NotNull final List<String> keys) {
        if (tree instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                keys.add((String) key);
                collectKeys(value, keys);
            });
        } else if (tree instanceof List<?> list) {
            list.forEach(element -> collectKeys(element, keys));
        }
    }

    /**
     * Describes the first difference of two canonical trees, with text spelled out as code points.
     *
     * @param expected the expected tree
     * @param actual   the actual tree
     * @return the path and both values, or {@code "equal"}
     */
    @NotNull
    public static String mismatch(@NotNull final Object expected, @NotNull final Object actual) {
        final String found = mismatch("$", expected, actual);
        return found != null ? found : "equal";
    }

    @Nullable
    private static String mismatch(@NotNull final String path, @NotNull final Object expected,
                                   @NotNull final Object actual) {
        if (expected instanceof Map<?, ?> left && actual instanceof Map<?, ?> right) {
            for (final Map.Entry<?, ?> entry : left.entrySet()) {
                final String child = path + "." + spell(String.valueOf(entry.getKey()));
                if (!right.containsKey(entry.getKey())) {
                    return child + " is missing; keys there: "
                            + right.keySet().stream().map(key -> spell(String.valueOf(key))).toList();
                }
                final String found = mismatch(child, entry.getValue(), right.get(entry.getKey()));
                if (found != null) {
                    return found;
                }
            }
            return left.size() == right.size() ? null : path + " has more keys: " + right.keySet().stream()
                    .filter(key -> !left.containsKey(key)).map(key -> spell(String.valueOf(key))).toList();
        }
        if (expected instanceof List<?> left && actual instanceof List<?> right) {
            if (left.size() != right.size()) {
                return path + " has " + right.size() + " elements instead of " + left.size();
            }
            for (int i = 0; i < left.size(); i++) {
                final String found = mismatch(path + "[" + i + "]", left.get(i), right.get(i));
                if (found != null) {
                    return found;
                }
            }
            return null;
        }
        return expected.equals(actual) ? null
                : path + ": expected " + describe(expected) + " but was " + describe(actual);
    }

    @NotNull
    private static String describe(@NotNull final Object value) {
        return value instanceof String text ? "text " + spell(text) : value.getClass().getSimpleName() + " " + value;
    }

    /**
     * Spells text with every character outside printable ASCII as {@code \\uXXXX}.
     *
     * @param text the text
     * @return the spelled text in quotes
     */
    @NotNull
    public static String spell(@NotNull final String text) {
        final StringBuilder out = new StringBuilder("\"");
        text.chars().forEach(c -> out.append(c >= 0x20 && c < 0x7F ? String.valueOf((char) c)
                : String.format("\\u%04X", c)));
        return out.append('"').toString();
    }

    /**
     * The null value of a raw or canonical tree.
     */
    public enum Nil {
        /** The only value. */
        NULL
    }

    /**
     * A number by its value and by whether it was written as a decimal.
     *
     * @param value    the value as the text of a {@code BigDecimal} without trailing zeros, such as {@code 1.5}
     *                 or {@code 1E+3}, or {@code NaN}, {@code Infinity},
     *                 {@code -Infinity} or {@code -0.0}
     * @param floating whether the number is a decimal, such as {@code 1.0}, and not a whole number
     */
    public record Num(@NotNull String value, boolean floating) {

        /**
         * Reads a number of any Java type through its text.
         *
         * @param number the number
         * @return its canonical form
         */
        @NotNull
        public static Num of(@NotNull final Number number) {
            final String text = number.toString();
            switch (text) {
                case "NaN", "Infinity", "-Infinity" -> {
                    return new Num(text, true);
                }
                default -> {
                    // Whole numbers of every Java type print without a point or an exponent
                    // A BigDecimal is a decimal even if it has no point, as YAML's "1._" is read as BigDecimal 1
                    final boolean floating = number instanceof BigDecimal || !(number instanceof BigInteger)
                            && text.chars().anyMatch(c -> c == '.' || c == 'e' || c == 'E');
                    final BigDecimal decimal;
                    try {
                        decimal = new BigDecimal(text);
                    } catch (final NumberFormatException beyondBigDecimal) {
                        // Gson keeps the text of a number such as 1E99999999999, which no BigDecimal holds
                        return new Num(text, floating);
                    }
                    if (floating && decimal.signum() == 0 && text.startsWith("-")) {
                        return new Num("-0.0", true);
                    }
                    // Not toPlainString: 1e100000066 would need 100 million digits
                    final String canonical = decimal.signum() == 0
                            ? "0"
                            : decimal.stripTrailingZeros().toString();
                    return new Num(canonical, floating);
                }
            }
        }
    }
}
