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

import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

/**
 * Generates random models for {@link Trees} from a seed, so that every failure can be replayed.
 *
 * <p>The values are biased towards the edges: numbers at the limits of their class, negative zero, NaN, infinity,
 * decimals with more digits than a {@code double} holds, and text that looks like a number, a boolean, a date or
 * null, with surrogate pairs, combining marks and control characters. The depth stays moderate.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class TreeGen {

    /** Text that a format could take for something else than text. */
    private static final String[] TRICKY_TEXT = {
        "", " ", "null", "Null", "NULL", "~", "true", "false", "yes", "no", "on", "off", "Y", "n",
        "0", "-0", "1", "007", "01234", "0x1F", "0o17", "0b101", "1e3", "1.0", "1.10", "-1.5", "+1", ".5",
        "1_000", "inf", "-inf", "nan", ".inf", "-.inf", ".nan", "NaN", "Infinity", "12:30", "1:20:30",
        "2024-01-02", "2024-01-02T03:04:05Z", "1979-05-27 07:32:00", "1234567890123456789", "-12345678901234567890",
        "a.b", "a b", "#comment", "key = value", "[table]", "{}", "[]", "- item", "? q", ": c", "&anchor", "*alias",
        "!tag", "%dir", "@at", "`tick`", "'single'", "\"double\"", "back\\slash", "tab\there", "line\nbreak",
        "cr\rlf", "crlf\r\n", "trailing ", " leading", "<xml/>", "&amp;", "]]>", "é", "e\u0301", "漢字", "😀",
        "a😀b", "\u200F", "\u202Eevil", "\uFEFFbom", "\u0001ctrl", "\u007Fdel", "\u0085nel", "\u2028sep"
    };

    private static final int[] INT_EDGES = {Integer.MIN_VALUE, Integer.MIN_VALUE + 1, -1, 0, 1, Integer.MAX_VALUE};

    private static final long[] LONG_EDGES = {
        Long.MIN_VALUE, Long.MIN_VALUE + 1, -1L, 0L, 1L, Long.MAX_VALUE, 1234567890123456789L, -1234567890123456789L,
        (long) Integer.MAX_VALUE + 1, (long) Integer.MIN_VALUE - 1, 9_007_199_254_740_993L
    };

    private static final double[] DOUBLE_EDGES = {
        0.0, -0.0, 1.0, -1.0, 0.1, 1.1, 2.0, 1e308, -1e308, Double.MAX_VALUE, -Double.MAX_VALUE, Double.MIN_VALUE,
        Double.MIN_NORMAL, 1e-320, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1e16, 1e17,
        9_007_199_254_740_993.0, 123456.789e3, 0.30000000000000004
    };

    private static final float[] FLOAT_EDGES = {
        0.0f, -0.0f, 1.1f, Float.MAX_VALUE, Float.MIN_VALUE, Float.MIN_NORMAL, Float.NaN, Float.POSITIVE_INFINITY,
        Float.NEGATIVE_INFINITY, 16_777_217f, 0.1f
    };

    private static final String[] DECIMAL_EDGES = {
        "1.10", "0.1000000000000000055511151231257827", "3.141592653589793238462643383279502884197",
        "-0.00000000000000000000000000000000001", "1e400", "-1e400", "1E+3", "1.0E-400", "12345678901234567890.5",
        "0.0", "100", "-7"
    };

    private static final String[] BIG_INTEGER_EDGES = {
        "9223372036854775808", "-9223372036854775809", "18446744073709551616", "-18446744073709551616",
        "123456789012345678901234567890", "-123456789012345678901234567890", "0", "5", "-5"
    };

    @NotNull
    private final SplittableRandom random;

    private final boolean nullsInLists;

    private final int maxDepth;

    private final int maxWidth;

    /**
     * Creates a generator.
     *
     * @param seed         the seed
     * @param nullsInLists whether a list can contain null, which TOML cannot hold
     * @param maxDepth     the deepest nesting of lists and maps
     * @param maxWidth     the most entries of one list or map
     */
    public TreeGen(final long seed, final boolean nullsInLists, final int maxDepth, final int maxWidth) {
        this.random = new SplittableRandom(seed);
        this.nullsInLists = nullsInLists;
        this.maxDepth = maxDepth;
        this.maxWidth = maxWidth;
    }

    /**
     * Creates a generator with null in lists, depth 5 and width 6.
     *
     * @param seed the seed
     * @return the generator, never {@code null}
     */
    @NotNull
    public static TreeGen of(final long seed) {
        return new TreeGen(seed, true, 5, 6);
    }

    /**
     * Returns a fixed list of seeds.
     *
     * @param count the number of seeds
     * @return the seeds, the same on every run
     */
    @NotNull
    public static LongStream seeds(final int count) {
        return LongStream.range(1, count + 1L).map(i -> i * 0x9E3779B97F4A7C15L);
    }

    /**
     * Returns the underlying random source, for choices of the test itself.
     *
     * @return the random source, never {@code null}
     */
    @NotNull
    public SplittableRandom random() {
        return this.random;
    }

    /**
     * Generates a map at the root, as a document of every format has it.
     *
     * @return a {@link LinkedHashMap} model, never {@code null}
     */
    @NotNull
    public Map<String, Object> document() {
        return this.map(0);
    }

    /**
     * Generates any value.
     *
     * @return the model, never {@code null}
     */
    @NotNull
    public Object value() {
        return this.value(0, true);
    }

    @NotNull
    private Object value(final int depth, final boolean nullAllowed) {
        final int choice = this.random.nextInt(depth >= this.maxDepth ? 8 : 11);
        return switch (choice) {
            case 0 -> nullAllowed ? Trees.NULL : this.text();
            case 1 -> this.random.nextBoolean();
            case 2, 3 -> this.text();
            case 4, 5, 6, 7 -> this.number();
            case 8 -> this.list(depth + 1);
            default -> this.map(depth + 1);
        };
    }

    @NotNull
    private List<Object> list(final int depth) {
        final int size = this.random.nextInt(this.maxWidth + 1);
        final List<Object> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(this.value(depth, this.nullsInLists));
        }
        return list;
    }

    @NotNull
    private Map<String, Object> map(final int depth) {
        final int size = this.random.nextInt(this.maxWidth + 1);
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            map.put(this.key(), this.value(depth, true));
        }
        return map;
    }

    /**
     * Generates a key: mostly a plain name, sometimes tricky text.
     *
     * @return the key, never {@code null}
     */
    @NotNull
    public String key() {
        if (this.random.nextInt(4) == 0) {
            return this.text();
        }
        return this.name();
    }

    /**
     * Generates a plain name: a letter, then letters, digits and underscores.
     *
     * @return the name, never {@code null}
     */
    @NotNull
    public String name() {
        final int length = 1 + this.random.nextInt(8);
        final StringBuilder name = new StringBuilder(length);
        name.append((char) ('a' + this.random.nextInt(26)));
        for (int i = 1; i < length; i++) {
            final int c = this.random.nextInt(38);
            name.append(c < 26 ? (char) ('a' + c) : c < 36 ? (char) ('0' + c - 26) : '_');
        }
        return name.toString();
    }

    /**
     * Generates text: tricky text, random printable text or random code points of the whole range.
     *
     * @return the text, never {@code null}
     */
    @NotNull
    public String text() {
        return switch (this.random.nextInt(4)) {
            case 0, 1 -> TRICKY_TEXT[this.random.nextInt(TRICKY_TEXT.length)];
            case 2 -> this.printable();
            default -> this.codePoints();
        };
    }

    @NotNull
    private String printable() {
        final int length = this.random.nextInt(12);
        final StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            text.append((char) (' ' + this.random.nextInt(95)));
        }
        return text.toString();
    }

    @NotNull
    private String codePoints() {
        final int length = this.random.nextInt(6);
        final StringBuilder text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            int codePoint;
            do {
                codePoint = this.random.nextInt(this.random.nextBoolean() ? 0x800 : Character.MAX_CODE_POINT + 1);
            } while (Character.isSurrogate((char) codePoint) && codePoint <= Character.MAX_VALUE);
            text.appendCodePoint(codePoint);
        }
        return text.toString();
    }

    /**
     * Generates a number of any class, half of them at an edge.
     *
     * @return the number, never {@code null}
     */
    @NotNull
    public Number number() {
        final boolean edge = this.random.nextBoolean();
        return switch (this.random.nextInt(8)) {
            case 0 -> edge ? INT_EDGES[this.random.nextInt(INT_EDGES.length)] : this.random.nextInt();
            case 1 -> edge ? LONG_EDGES[this.random.nextInt(LONG_EDGES.length)] : this.random.nextLong();
            case 2 -> (short) this.random.nextInt();
            case 3 -> (byte) this.random.nextInt();
            case 4 -> edge ? FLOAT_EDGES[this.random.nextInt(FLOAT_EDGES.length)]
                    : Float.intBitsToFloat(this.random.nextInt());
            case 5 -> edge ? DOUBLE_EDGES[this.random.nextInt(DOUBLE_EDGES.length)] : this.randomDouble();
            case 6 -> edge ? new BigDecimal(DECIMAL_EDGES[this.random.nextInt(DECIMAL_EDGES.length)])
                    : new BigDecimal(new BigInteger(1 + this.random.nextInt(120), new java.util.Random(
                    this.random.nextLong())), this.random.nextInt(-20, 60));
            default -> edge ? new BigInteger(BIG_INTEGER_EDGES[this.random.nextInt(BIG_INTEGER_EDGES.length)])
                    : new BigInteger(64 + this.random.nextInt(80), new java.util.Random(this.random.nextLong()))
                    .multiply(BigInteger.valueOf(this.random.nextBoolean() ? 1 : -1));
        };
    }

    private double randomDouble() {
        return this.random.nextBoolean() ? Double.longBitsToDouble(this.random.nextLong())
                : (this.random.nextDouble() - 0.5) * Math.pow(10, this.random.nextInt(-10, 20));
    }
}
