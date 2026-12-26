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

package de.splatgames.aether.datafixers.api.testsupport;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Supplier;
import java.util.stream.LongStream;

/**
 * A small seeded generator for property tests.
 *
 * <p>Every value comes from a {@link SplittableRandom} with a fixed seed, so a failing case is replayed by running the
 * same seed again. {@link #forAll(long, int, Property)} names the seed and the case in the failure message.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class Gen {

    /**
     * Characters that break naive text handling: surrogate pairs, combining marks, wide characters, line breaks,
     * a byte order mark, bidi controls, NUL and quotes.
     */
    private static final String[] AWKWARD = {
            "\uD83D\uDE00", "\uD834\uDD1E", "e\u0301", "\u4E2D\u6587", "\r\n", "\r", "\n", "\uFEFF",
            "\u202E", "\u200F", "\u0000", "\"", "\\", "'", "\t", " ", "", "\u00DF", "\uFFFF", "\u007F"
    };

    private final SplittableRandom random;

    /**
     * Creates a generator for one seed.
     *
     * @param seed the seed
     */
    public Gen(final long seed) {
        this.random = new SplittableRandom(seed);
    }

    /**
     * Returns the fixed seeds every property test runs with.
     *
     * @return the seeds, never {@code null}
     */
    @NotNull
    public static LongStream seeds() {
        return LongStream.of(1L, 2L, 3L, 42L, 1_000_003L, 0xCAFEBABEL, -7L, 20_261_226L);
    }

    /**
     * Runs a property for a number of generated cases and names seed and case when it fails.
     *
     * @param seed     the seed of the generator
     * @param cases    how many cases to generate
     * @param property the property to check, must not be {@code null}
     */
    public static void forAll(final long seed, final int cases, @NotNull final Property property) {
        final Gen gen = new Gen(seed);
        for (int i = 0; i < cases; i++) {
            try {
                property.check(gen, i);
            } catch (final Exception | AssertionError e) {
                throw new AssertionError("Property failed for seed " + seed + ", case " + i + ": "
                        + e.getMessage(), e);
            }
        }
    }

    /**
     * Returns an int from {@code 0} (inclusive) to {@code bound} (exclusive).
     *
     * @param bound the upper bound, greater than zero
     * @return the int
     */
    public int nextInt(final int bound) {
        return this.random.nextInt(bound);
    }

    /**
     * Returns an int between both bounds, both inclusive.
     *
     * @param min the lower bound
     * @param max the upper bound
     * @return the int
     */
    public int between(final int min, final int max) {
        return (int) this.random.nextLong(min, (long) max + 1);
    }

    /**
     * Returns {@code true} with the given probability.
     *
     * @param probability a probability from 0 to 1
     * @return the coin
     */
    public boolean chance(final double probability) {
        return this.random.nextDouble() < probability;
    }

    /**
     * Returns a boolean.
     *
     * @return the boolean
     */
    public boolean nextBoolean() {
        return this.random.nextBoolean();
    }

    /**
     * Returns an int, often one at an edge of the range.
     *
     * @return the int
     */
    public int anyInt() {
        return switch (this.random.nextInt(8)) {
            case 0 -> pick(Integer.MIN_VALUE, Integer.MAX_VALUE, 0, -1, 1, Integer.MIN_VALUE + 1,
                    Integer.MAX_VALUE - 1);
            case 1, 2 -> this.random.nextInt(-100, 101);
            default -> this.random.nextInt();
        };
    }

    /**
     * Returns a long, often one at an edge of the range.
     *
     * @return the long
     */
    public long anyLong() {
        return switch (this.random.nextInt(8)) {
            case 0 -> pickLong(Long.MIN_VALUE, Long.MAX_VALUE, 0L, -1L, 1L, (long) Integer.MAX_VALUE + 1,
                    (long) Integer.MIN_VALUE - 1, 1L << 53, (1L << 53) + 1);
            case 1, 2 -> this.random.nextLong(-100, 101);
            default -> this.random.nextLong();
        };
    }

    /**
     * Returns a finite double, often one at an edge: zero of both signs, the smallest and largest values.
     *
     * @return the double
     */
    public double finiteDouble() {
        return switch (this.random.nextInt(8)) {
            case 0 -> pickDouble(0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE, Double.MAX_VALUE,
                    -Double.MAX_VALUE, 1e308, Double.MIN_NORMAL, 0.1, 1.0 / 3.0, 9_007_199_254_740_993.0);
            case 1 -> this.random.nextInt(-1000, 1000);
            case 2 -> this.random.nextDouble() * 1e-300;
            default -> {
                final double bits = Double.longBitsToDouble(this.random.nextLong());
                yield Double.isFinite(bits) ? bits : this.random.nextDouble();
            }
        };
    }

    /**
     * Returns a finite float, often one at an edge.
     *
     * @return the float
     */
    public float finiteFloat() {
        return switch (this.random.nextInt(6)) {
            case 0 -> (float) pickDouble(0.0f, -0.0f, Float.MIN_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE,
                    Float.MIN_NORMAL, 0.1f, 16_777_217f);
            case 1 -> this.random.nextInt(-1000, 1000);
            default -> {
                final float bits = Float.intBitsToFloat(this.random.nextInt());
                yield Float.isFinite(bits) ? bits : (float) this.random.nextDouble();
            }
        };
    }

    /**
     * Returns a string of up to {@code maxLength} pieces; many pieces are awkward characters.
     *
     * @param maxLength the largest number of pieces
     * @return the string, never {@code null}
     */
    @NotNull
    public String string(final int maxLength) {
        final int length = this.random.nextInt(maxLength + 1);
        final StringBuilder builder = new StringBuilder();
        for (int i = 0; i < length; i++) {
            switch (this.random.nextInt(4)) {
                case 0 -> builder.append(AWKWARD[this.random.nextInt(AWKWARD.length)]);
                case 1 -> builder.appendCodePoint(this.random.nextInt(0x20, 0x7F));
                case 2 -> builder.appendCodePoint(validCodePoint());
                default -> builder.append((char) ('a' + this.random.nextInt(26)));
            }
        }
        return builder.toString();
    }

    /**
     * Returns a short name made of ASCII letters, digits and underscores, never empty.
     *
     * @return the name, never {@code null}
     */
    @NotNull
    public String name() {
        final int length = 1 + this.random.nextInt(8);
        final StringBuilder builder = new StringBuilder();
        for (int i = 0; i < length; i++) {
            final String alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_";
            builder.append(alphabet.charAt(this.random.nextInt(i == 0 ? 52 : alphabet.length())));
        }
        return builder.toString();
    }

    /**
     * Returns a list of up to {@code maxSize} generated elements.
     *
     * @param maxSize the largest size
     * @param element the element generator, must not be {@code null}
     * @param <A>     the element type
     * @return a mutable list, never {@code null}
     */
    @NotNull
    public <A> List<A> listOf(final int maxSize, @NotNull final Supplier<A> element) {
        final int size = this.random.nextInt(maxSize + 1);
        final List<A> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(element.get());
        }
        return list;
    }

    /**
     * Picks one of the given values.
     *
     * @param values the candidates, at least one
     * @param <A>    the type of the values
     * @return one of them
     */
    @SafeVarargs
    @NotNull
    public final <A> A oneOf(@NotNull final A... values) {
        return values[this.random.nextInt(values.length)];
    }

    private int pick(final int... values) {
        return values[this.random.nextInt(values.length)];
    }

    private long pickLong(final long... values) {
        return values[this.random.nextInt(values.length)];
    }

    private double pickDouble(final double... values) {
        return values[this.random.nextInt(values.length)];
    }

    private int validCodePoint() {
        while (true) {
            final int codePoint = this.random.nextInt(0x80, 0x110000);
            if (codePoint < Character.MIN_SURROGATE || codePoint > Character.MAX_SURROGATE) {
                return codePoint;
            }
        }
    }

    /**
     * One property, checked for one generated case.
     */
    @FunctionalInterface
    public interface Property {

        /**
         * Checks the property for one case.
         *
         * @param gen  the generator of this run, must not be {@code null}
         * @param index the number of the case
         * @throws Exception if the check fails with an exception
         */
        void check(@NotNull final Gen gen, final int index) throws Exception;
    }
}
