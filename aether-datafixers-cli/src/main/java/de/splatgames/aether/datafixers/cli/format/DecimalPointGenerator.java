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

package de.splatgames.aether.datafixers.cli.format;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.util.JsonGeneratorDelegate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.math.BigDecimal;

/**
 * A generator that writes no decimal like an integer.
 *
 * <p>{@link BigDecimal#toString()} gives {@code 10} for a value read from {@code 1.0e1}, which is an
 * integer for the next reader. This generator writes {@code 10.0}.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class DecimalPointGenerator extends JsonGeneratorDelegate {

    /**
     * Whether a number with an exponent needs a decimal point as well.
     */
    private final boolean pointBeforeExponent;

    /**
     * Creates the generator.
     *
     * @param delegate            the generator that writes the text
     * @param pointBeforeExponent {@code true} to write {@code 1.0E-7} for {@code 1E-7}. YAML 1.1 needs
     *                            the point: without it, a parser such as SnakeYAML reads text
     */
    DecimalPointGenerator(@NotNull final JsonGenerator delegate, final boolean pointBeforeExponent) {
        super(delegate, false);
        this.pointBeforeExponent = pointBeforeExponent;
    }

    /**
     * {@inheritDoc}
     *
     * @param value the decimal to write, or {@code null}
     * @throws IOException if the text cannot be written
     */
    @Override
    public void writeNumber(@Nullable final BigDecimal value) throws IOException {
        if (value == null) {
            writeNull();
            return;
        }
        super.writeNumber(spell(value, this.pointBeforeExponent));
    }

    /**
     * Spells a decimal so that every reader takes it for a decimal again.
     *
     * <p>{@code 10} becomes {@code 10.0}, a zero becomes {@code 0.0}, and with {@code pointBeforeExponent}
     * {@code 1E+5} becomes {@code 1.0E+5}, but {@code 6E+1} becomes {@code 60.0}, so that writing what was read
     * gives the same text again. A spelling that has a point already stays as
     * {@link BigDecimal#toString()} gives it, so all digits are kept.</p>
     *
     * @param value               the decimal
     * @param pointBeforeExponent {@code true} to put a point before an exponent as well
     * @return the spelling, never {@code null}
     */
    @NotNull
    static String spell(@NotNull final BigDecimal value, final boolean pointBeforeExponent) {
        final String text = value.toString();
        final int exponent = text.indexOf('E');
        if (text.indexOf('.') >= 0 || exponent >= 0 && !pointBeforeExponent) {
            return text;
        }
        if (value.signum() == 0) {
            // 0.0E+6 would be read as 0E+5: each round would move the exponent
            return "0.0";
        }
        if (exponent < 0) {
            return text + ".0";
        }
        final String withPoint = text.substring(0, exponent) + ".0" + text.substring(exponent);
        // 6E+1 would become 6.0E+1, which a reader takes for 60 and writes as 60.0: write that at once
        return new BigDecimal(withPoint).toString().indexOf('E') < 0 ? value.toPlainString() + ".0" : withPoint;
    }
}
