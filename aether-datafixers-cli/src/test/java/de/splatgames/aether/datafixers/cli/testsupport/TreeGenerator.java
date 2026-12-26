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

import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Seeded generator of raw trees (see {@link Trees}) with the edge cases of text and numbers.
 *
 * <p>The same seed and profile always give the same tree, so a failure message that names both can be replayed.
 * The depth stays at most {@link Profile#maxDepth()}.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class TreeGenerator {

    /** Text that every format can hold. */
    private static final List<String> TEXT = List.of(
            "", "a", "Steve", "Jürgen", "日本語", "🎮", "a🎮b", "e\u0301", "\u202Eabc", "line\nbreak", "cr\r\nlf",
            "tab\there", "quote\"", "back\\slash", "<&>", "it's", "null", "true", "false", "123", "-1", "1.5",
            "1e5", "yes", "no", "~", "- dash", "key: value", "#hash", "[1]", "{a}", "*alias", "&anchor", "%",
            "\uFEFFbom", "2026-12-24", "12:30", "0x1F", ".inf", ".nan", "\u00A0nbsp", "\u2028sep", "\u2029para", "nel\u0085nel", "\u0085");

    /** Text with control characters, which XML cannot hold. */
    private static final List<String> CONTROL = List.of("\u0001", "nul\u0000nul", "\u007F", "bell\u0007");

    private static final List<Number> WHOLE = List.of(
            0, 1, -1, 42, Integer.MAX_VALUE, Integer.MIN_VALUE, 2_147_483_648L, Long.MAX_VALUE, Long.MIN_VALUE,
            9_007_199_254_740_993L);

    private static final List<Number> DECIMAL = List.of(
            0.5, -2.25, 0.1, 1.0, 100.0, 1e308, 4.9e-324, Double.MAX_VALUE, Double.MIN_NORMAL, 1.0e-7, 123456.789,
            -1.0e20);

    private static final List<Number> BIG = List.of(
            new BigInteger("18446744073709551616"), new BigInteger("-99999999999999999999999"),
            new BigDecimal("3.14159265358979323846264338327950288"), new BigDecimal("0.10000000000000000001"),
            new BigDecimal("1.50"), new BigDecimal("1E+20000"), new BigDecimal("-2.5E-400"));

    private static final List<Number> NON_FINITE = List.of(
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);

    private final Profile profile;

    private final SplittableRandom random;

    /**
     * Creates a generator.
     *
     * @param profile what the format can hold
     * @param seed    the seed
     */
    public TreeGenerator(@NotNull final Profile profile, final long seed) {
        this.profile = profile;
        this.random = new SplittableRandom(seed);
    }

    /**
     * Generates a tree for the root of a document.
     *
     * @return the raw tree
     */
    @NotNull
    public Object document() {
        if (!this.profile.has(Feature.SCALAR_ROOT) || this.random.nextInt(4) != 0) {
            return map(0);
        }
        final Object value = value(0);
        return value == Trees.Nil.NULL ? text() : value;
    }

    /**
     * Generates a map for the root of a document.
     *
     * @param depth the current depth
     * @return a raw map
     */
    @NotNull
    public Map<String, Object> map(final int depth) {
        final Map<String, Object> map = new LinkedHashMap<>();
        final boolean mayBeEmpty = this.profile.has(depth > 0 ? Feature.EMPTY_CONTAINERS : Feature.EMPTY_ROOT);
        final int size = this.random.nextInt(mayBeEmpty ? 0 : 1, 5);
        for (int i = 0; i < size; i++) {
            map.put(key(), value(depth + 1));
        }
                return map;
    }

    @NotNull
    private Object value(final int depth) {
        final int kind = this.random.nextInt(depth >= this.profile.maxDepth() ? 4 : 6);
        return switch (kind) {
            case 0 -> text();
            case 1 -> number();
            case 2 -> this.random.nextBoolean();
            case 3 -> this.profile.has(Feature.NULLS) && this.random.nextInt(3) == 0 ? Trees.Nil.NULL : text();
            case 4 -> list(depth);
            default -> map(depth);
        };
    }

    @NotNull
    private List<Object> list(final int depth) {
        final List<Object> list = new ArrayList<>();
        final int size = this.random.nextInt(this.profile.has(Feature.EMPTY_CONTAINERS) ? 0 : 1, 4);
        for (int i = 0; i < size; i++) {
            final Object element = value(depth + 1);
            list.add(element == Trees.Nil.NULL && !this.profile.has(Feature.NULLS_IN_LISTS) ? text() : element);
        }
        return list;
    }

    /**
     * Generates a text value.
     *
     * @return the text
     */
    @NotNull
    public String text() {
        final int pick = this.random.nextInt(10);
        if (pick == 0 && this.profile.has(Feature.CONTROL_CHARACTERS)) {
            return CONTROL.get(this.random.nextInt(CONTROL.size()));
        }
        if (pick == 1) {
            // Two fragments, so that edge cases meet
            return TEXT.get(this.random.nextInt(TEXT.size())) + TEXT.get(this.random.nextInt(TEXT.size()));
        }
        return TEXT.get(this.random.nextInt(TEXT.size()));
    }

    @NotNull
    private String key() {
        if (!this.profile.has(Feature.ANY_KEYS)) {
            return "k" + this.random.nextInt(1000);
        }
        String text = text();
        while (text.indexOf('\u0085') >= 0 && !this.profile.has(Feature.NEXT_LINE_IN_KEYS)) {
            text = text();
        }
        return text.isEmpty() ? "empty" : text;
    }

    @NotNull
    private Number number() {
        final int pick = this.random.nextInt(10);
        if (pick < 4) {
            return pick == 0 ? this.random.nextLong() : WHOLE.get(this.random.nextInt(WHOLE.size()));
        }
        if (pick < 7) {
            return DECIMAL.get(this.random.nextInt(DECIMAL.size()));
        }
        if (pick == 7 && this.profile.has(Feature.BIG_NUMBERS)) {
            return BIG.get(this.random.nextInt(BIG.size()));
        }
        if (pick == 8 && this.profile.has(Feature.NON_FINITE)) {
            return NON_FINITE.get(this.random.nextInt(NON_FINITE.size()));
        }
        if (pick == 9 && this.profile.has(Feature.NEGATIVE_ZERO)) {
            return -0.0;
        }
        return this.random.nextInt(-1000, 1000);
    }

    /**
     * Something a format can hold. A profile without it gets no such value.
     */
    public enum Feature {
        /** A document can be a single value instead of a map. */
        SCALAR_ROOT,
        /** A document can be an empty map. */
        EMPTY_ROOT,
        /** Null is a value of a map. */
        NULLS,
        /** Null is an element of a list. */
        NULLS_IN_LISTS,
        /** Maps and lists inside the document can be empty. */
        EMPTY_CONTAINERS,
        /** NaN and the infinities survive. */
        NON_FINITE,
        /** The sign of {@code -0.0} survives. */
        NEGATIVE_ZERO,
        /** Numbers beyond long and double survive with all their digits. */
        BIG_NUMBERS,
        /** Text can hold control characters. */
        CONTROL_CHARACTERS,
        /** Keys can be any text, not only simple names. */
        ANY_KEYS,
        /** Keys can hold U+0085 (next line), which Jackson writes raw in a plain key and reads back as a space. */
        NEXT_LINE_IN_KEYS
    }

    /**
     * What a format can hold.
     *
     * @param features the features of the format
     * @param maxDepth the deepest level of nesting
     */
    public record Profile(@NotNull Set<Feature> features, int maxDepth) {

        /**
         * Creates a profile.
         *
         * @param maxDepth the deepest level of nesting
         * @param features the features of the format
         * @return the profile
         */
        @NotNull
        public static Profile of(final int maxDepth, @NotNull final Feature... features) {
            final Set<Feature> set = EnumSet.noneOf(Feature.class);
            set.addAll(Arrays.asList(features));
            return new Profile(Collections.unmodifiableSet(set), maxDepth);
        }

        /**
         * Creates a profile with every feature but the given ones.
         *
         * @param maxDepth the deepest level of nesting
         * @param missing  the features the format lacks
         * @return the profile
         */
        @NotNull
        public static Profile allBut(final int maxDepth, @NotNull final Feature... missing) {
            final Set<Feature> set = EnumSet.allOf(Feature.class);
            set.removeAll(Arrays.asList(missing));
            return new Profile(Collections.unmodifiableSet(set), maxDepth);
        }

        /**
         * Tells whether the format has a feature.
         *
         * @param feature the feature
         * @return whether the profile contains it
         */
        public boolean has(@NotNull final Feature feature) {
            return this.features.contains(feature);
        }
    }
}
