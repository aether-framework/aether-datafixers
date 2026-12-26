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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.util.JsonParserDelegate;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * A parser that gives a decimal as {@link java.math.BigDecimal}, so that it keeps all its digits.
 *
 * <p>Infinite numbers, NaN and the negative zero are given as {@code double}, because
 * {@link java.math.BigDecimal} has no such values.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class ExactDecimalParser extends JsonParserDelegate {

    /**
     * Creates the parser.
     *
     * @param delegate the parser that reads the text
     */
    ExactDecimalParser(@NotNull final JsonParser delegate) {
        super(delegate);
    }

    /**
     * {@inheritDoc}
     *
     * @return {@link JsonParser.NumberTypeFP#DOUBLE64} for a value that only {@code double} has, otherwise
     *         {@link JsonParser.NumberTypeFP#BIG_DECIMAL}; never {@code null}
     * @throws IOException if the number cannot be read
     */
    @NotNull
    @Override
    public NumberTypeFP getNumberTypeFP() throws IOException {
        return isNaN() || isNegativeZero() ? NumberTypeFP.DOUBLE64 : NumberTypeFP.BIG_DECIMAL;
    }

    /**
     * Checks whether the current number is a zero with a minus sign.
     *
     * @return {@code true} for {@code -0.0} and its other spellings, not for a tiny number
     * @throws IOException if the text cannot be read
     */
    private boolean isNegativeZero() throws IOException {
        final char[] text = getTextCharacters();
        final int start = getTextOffset();
        if (text[start] != '-') {
            return false;
        }
        for (int i = start + 1; i < start + getTextLength(); i++) {
            if (text[i] == 'e' || text[i] == 'E') {
                return true;
            }
            if (text[i] >= '1' && text[i] <= '9') {
                return false;
            }
        }
        return true;
    }
}
