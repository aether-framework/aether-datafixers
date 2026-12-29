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
package de.splatgames.aether.datafixers.codec.toml.jackson;

import com.fasterxml.jackson.databind.JsonNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;

/**
 * Writes TOML values of every kind of number, each with the value that its text stands for, for the property and
 * fuzz tests of the TOML mapper.
 *
 * <p>The values are integers in all four bases with signs and underscores, decimals with fractions and exponents,
 * among them many negative whole decimals with 19 or more digits before the point and about 40 zeros after it, the
 * spelling the mapper uses inside for long negative integers, and {@code inf}, {@code nan}, dates and times. The
 * expected value is worked out from the text alone, by the rules of TOML, without the code under test.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class TomlSpellings {

    /** Dates and times, which the mapper reads as text. */
    private static final List<String> DATES = List.of("1979-05-27", "07:32:00", "00:32:00.999999",
            "1979-05-27T07:32:00Z", "1979-05-27T00:32:00.999999-07:00", "1979-05-27 07:32:00",
            "1979-05-27T07:32:00.1234567890123456789012", "1979-05-27T00:32:00-07:00");

    private TomlSpellings() {
    }

    /**
     * A source of choices: a seeded random generator or the data of a fuzzer.
     */
    @FunctionalInterface
    interface Choices {

        /**
         * Returns a number from {@code 0} to {@code bound - 1}.
         *
         * @param bound the number of possible values, at least 1
         * @return the choice
         */
        int next(final int bound);
    }

    /**
     * A value as it is written in TOML, and the value it stands for.
     *
     * @param text     the text of the value
     * @param expected a {@link BigInteger} for an integer, a {@link BigDecimal} for a decimal, a {@link Double} for
     *                 {@code inf} and {@code nan}, or a {@link String} for a date or time, which is read as text
     */
    record Spelling(@NotNull String text, @NotNull Object expected) {

        /**
         * Returns the value as the mapper writes it: a decimal without digits after the point, such as {@code 1e0},
         * gets a {@code .0}, because its text would otherwise be an integer.
         *
         * @return the value after writing and reading; never {@code null}
         */
        @NotNull
        Spelling written() {
            if (this.expected instanceof BigDecimal decimal && decimal.scale() == 0) {
                return new Spelling(this.text, decimal.setScale(1));
            }
            return this;
        }

        /**
         * Tells how a node differs from the value, or that it does not.
         *
         * @param node the node read from the text
         * @return {@code null} if the node holds the value as written, otherwise a description
         */
        @Nullable
        String mismatch(@Nullable final JsonNode node) {
            if (node == null) {
                return this.text + ": missing";
            }
            final boolean same;
            if (this.expected instanceof BigInteger integer) {
                same = node.isIntegralNumber() && node.bigIntegerValue().equals(integer);
            } else if (this.expected instanceof BigDecimal decimal) {
                same = node.isBigDecimal() && node.decimalValue().equals(decimal); // equals compares the scale
            } else if (this.expected instanceof Double value) {
                same = node.isDouble() && Double.valueOf(node.doubleValue()).equals(value);
            } else {
                same = node.isTextual() && node.textValue().equals(this.expected);
            }
            return same ? null : this.text + ": expected " + this.expected + " ("
                    + this.expected.getClass().getSimpleName() + "), read " + node + " ("
                    + node.getClass().getSimpleName() + ")";
        }
    }

    /**
     * Writes one value.
     *
     * @param choices the source of choices
     * @return the value and its meaning; never {@code null}
     */
    @NotNull
    static Spelling next(@NotNull final Choices choices) {
        return switch (choices.next(10)) {
            case 0, 1 -> decimalInteger(choices);
            case 2 -> otherBase(choices);
            case 3, 4 -> decimal(choices);
            case 5, 6, 7 -> marked(choices);
            case 8 -> special(choices);
            default -> date(choices);
        };
    }

    /**
     * Writes a negative whole decimal with 19 or more digits before the point and 38 to 42, or many more, zeros
     * after it, in plain or exponent form: the spelling of a long negative integer inside the mapper, and its
     * neighbours.
     *
     * @param choices the source of choices
     * @return the decimal; never {@code null}
     */
    @NotNull
    static Spelling marked(@NotNull final Choices choices) {
        final String digits = digits(choices, 19 + choices.next(choices.next(4) == 0 ? 40 : 4), true);
        final int[] scales = {38, 39, 40, 40, 40, 41, 42, 80};
        final int scale = scales[choices.next(scales.length)];
        final String fraction = choices.next(6) == 0 ? "0".repeat(scale - 1) + (1 + choices.next(9))
                : "0".repeat(scale);
        final String plain = "-" + digits + "." + fraction;
        final String text = switch (choices.next(4)) {
            case 0 -> "-" + digits + fraction + (choices.next(2) == 0 ? "e-" : "E-") + scale;
            case 1 -> "-" + underscores(choices, digits) + "." + underscores(choices, fraction);
            case 2 -> plain + (choices.next(2) == 0 ? "e0" : "E+00");
            default -> plain;
        };
        return new Spelling(text, new BigDecimal(plain));
    }

    @NotNull
    private static Spelling decimalInteger(@NotNull final Choices choices) {
        final String digits = choices.next(8) == 0 ? "0" : digits(choices, 1 + choices.next(45), true);
        final String sign = sign(choices);
        return new Spelling(sign + underscores(choices, digits), new BigInteger(sign + digits));
    }

    @NotNull
    private static Spelling otherBase(@NotNull final Choices choices) {
        final int[] radixes = {16, 8, 2};
        final String[] prefixes = {"0x", "0o", "0b"};
        final int which = choices.next(3);
        final int radix = radixes[which];
        final StringBuilder digits = new StringBuilder();
        final int length = 1 + choices.next(radix == 2 ? 80 : 30);
        for (int i = 0; i < length; i++) {
            final char digit = Character.forDigit(choices.next(radix), radix);
            digits.append(choices.next(2) == 0 ? Character.toUpperCase(digit) : digit);
        }
        return new Spelling(prefixes[which] + underscores(choices, digits.toString()),
                new BigInteger(digits.toString(), radix));
    }

    @NotNull
    private static Spelling decimal(@NotNull final Choices choices) {
        final String integer = choices.next(4) == 0 ? "0" : digits(choices, 1 + choices.next(30), true);
        final boolean fraction = choices.next(3) != 0;
        final boolean exponent = !fraction || choices.next(2) == 0;
        final String digitsAfter = fraction ? digits(choices, 1 + choices.next(50), false) : "";
        final String power = exponent ? (choices.next(3) == 0 ? "-" : choices.next(2) == 0 ? "+" : "")
                + digits(choices, 1 + choices.next(3), false) : "";
        final String sign = sign(choices);
        final String plain = sign + integer + (fraction ? "." + digitsAfter : "") + (exponent ? "e" + power : "");
        final String text = sign + underscores(choices, integer) + (fraction ? "." + underscores(choices, digitsAfter)
                : "") + (exponent ? (choices.next(2) == 0 ? "e" : "E") + power : "");
        return new Spelling(text, new BigDecimal(plain));
    }

    @NotNull
    private static Spelling date(@NotNull final Choices choices) {
        final String date = DATES.get(choices.next(DATES.size()));
        return new Spelling(date, date.replace(' ', 'T')); // Jackson writes the space of a date-time as T
    }

    @NotNull
    private static Spelling special(@NotNull final Choices choices) {
        final String sign = sign(choices);
        if (choices.next(2) == 0) {
            return new Spelling(sign + "nan", Double.NaN);
        }
        return new Spelling(sign + "inf", "-".equals(sign) ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY);
    }

    @NotNull
    private static String sign(@NotNull final Choices choices) {
        return switch (choices.next(3)) {
            case 0 -> "-";
            case 1 -> "+";
            default -> "";
        };
    }

    /** Returns random digits; the first is not 0 if {@code leading} is set. */
    @NotNull
    private static String digits(@NotNull final Choices choices, final int length, final boolean leading) {
        final StringBuilder digits = new StringBuilder();
        for (int i = 0; i < length; i++) {
            digits.append((char) ('0' + (i == 0 && leading ? 1 + choices.next(9) : choices.next(10))));
        }
        return digits.toString();
    }

    /** Puts single underscores between some of the digits, sometimes. */
    @NotNull
    private static String underscores(@NotNull final Choices choices, @NotNull final String digits) {
        if (choices.next(2) == 0) {
            return digits;
        }
        final StringBuilder spelled = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && choices.next(4) == 0) {
                spelled.append('_');
            }
            spelled.append(digits.charAt(i));
        }
        return spelled.toString();
    }
}
