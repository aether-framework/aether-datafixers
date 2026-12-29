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
import java.util.List;
import java.util.SplittableRandom;
import java.util.regex.Pattern;

/**
 * Seeded generator of decimal numbers as text, in the syntax that JSON, YAML and TOML share.
 *
 * <p>A text has a point, an exponent or both, so every format reads a decimal. It ranges from decimals that a
 * {@code double} holds exactly, such as {@code 0.5}, to ones with 60 digits or an exponent far beyond a
 * {@code double}, such as {@code 1.5e+20000}. No text is a zero with a minus sign: {@link BigDecimal} has no
 * such value, so a test cannot state it by value.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class DecimalTexts {

    /** The syntax of a decimal in JSON, which YAML and TOML read as well. */
    private static final Pattern SHARED = Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][-+]?[0-9]+)?");

    /** Doubles at the edges, written as Java writes them. */
    private static final List<Double> EDGES = List.of(
            0.5, 0.1, 1.0, 1e308, 4.9e-324, Double.MAX_VALUE, Double.MIN_NORMAL, 1.0e-7, 123456.789, -1.0e20,
            2.2250738585072009e-308, 9007199254740993.0);

    private final SplittableRandom random;

    /**
     * Creates a generator.
     *
     * @param seed the seed
     */
    public DecimalTexts(final long seed) {
        this.random = new SplittableRandom(seed);
    }

    /**
     * Tells whether a text is a decimal in the shared syntax, with a point or an exponent.
     *
     * @param text the text
     * @return whether a JSON, YAML and TOML reader all take it for a decimal
     */
    public static boolean isSharedDecimal(@NotNull final String text) {
        return SHARED.matcher(text).matches() && (text.indexOf('.') >= 0 || text.indexOf('e') >= 0
                || text.indexOf('E') >= 0);
    }

    /**
     * Generates the next decimal.
     *
     * @return the text of the decimal
     */
    @NotNull
    public String next() {
        final int pick = this.random.nextInt(4);
        if (pick == 0) {
            return Double.toString(EDGES.get(this.random.nextInt(EDGES.size())));
        }
        if (pick == 1) {
            return Double.toString(this.random.nextDouble(-1e6, 1e6));
        }
        final String whole = digits(this.random.nextInt(1, 30), true);
        final boolean point = this.random.nextBoolean();
        final String fraction = point ? "." + digits(this.random.nextInt(1, 30), false) : "";
        final String exponent = !point || this.random.nextBoolean() ? exponent() : "";
        final String text = whole + fraction + exponent;
        final boolean zero = new BigDecimal(whole + fraction).signum() == 0;
        return !zero && this.random.nextInt(3) == 0 ? "-" + text : text;
    }

    @NotNull
    private String digits(final int length, final boolean leading) {
        final StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            // JSON allows no leading zero in front of other digits
            final int low = leading && i == 0 && length > 1 ? 1 : 0;
            text.append((char) ('0' + this.random.nextInt(low, 10)));
        }
        return text.toString();
    }

    @NotNull
    private String exponent() {
        final int range = this.random.nextInt(3);
        final int size = switch (range) {
            case 0 -> this.random.nextInt(0, 30);
            case 1 -> this.random.nextInt(290, 340);
            default -> this.random.nextInt(1000, 30000);
        };
        final String sign = switch (this.random.nextInt(3)) {
            case 0 -> "+";
            case 1 -> "-";
            default -> "";
        };
        return (this.random.nextBoolean() ? "e" : "E") + sign + size;
    }
}
