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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Checks that the mapper of {@link JacksonTomlOps#INSTANCE} refuses numbers that are longer than its parser accepts
 * in time that grows with their length, and still reads the longest numbers it accepts as they are written.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TOML numbers with very many digits")
class TomlLongDigitsTest {

    /**
     * Far more digits than the parser accepts.
     */
    private static final int MANY_DIGITS = 2_000_000;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"-1%s.0000000000000000000000000000000000000000", "-1%s.00000000000000000000000000000000000000000",
            "1%s.5", "-1%s"})
    @DisplayName("a number with far more digits than the parser accepts is refused without reading it")
    void veryLongNumbersAreRefusedQuickly(final String pattern) {
        final String toml = "x = " + String.format(pattern, "0".repeat(MANY_DIGITS)) + "\n";

        assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                assertThatThrownBy(() -> JacksonTomlOps.INSTANCE.mapper().readTree(toml))
                        .isInstanceOf(JsonProcessingException.class));
    }

    @Test
    @DisplayName("a marked decimal with as many digits as the parser accepts keeps its value")
    void longestAcceptedDecimalKeepsItsValue() throws Exception {
        final String digits = "-1" + "0".repeat(900);
        final String decimal = digits + ".0000000000000000000000000000000000000000";

        final JsonNode tree = JacksonTomlOps.INSTANCE.mapper().readTree("x = " + decimal + "\n");

        assertThat(tree.get("x").decimalValue()).isEqualByComparingTo(new BigDecimal(digits));
        assertThat(tree.get("x").decimalValue().scale()).isEqualTo(40);
    }
}
