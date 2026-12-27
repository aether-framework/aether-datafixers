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

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the limits of the mapper of {@link JacksonTomlOps#INSTANCE} for the length of integers and for nesting.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Reading limits of the TOML mapper")
class TomlReadingLimitsTest {

    private static JsonNode read(final String toml) throws JacksonException {
        return JacksonTomlOps.INSTANCE.mapper().readTree(toml);
    }

    private static String digits(final int count) {
        return "1" + "2".repeat(count - 1);
    }

    @ParameterizedTest(name = "sign \"{0}\"")
    @ValueSource(strings = {"", "-", "+"})
    @DisplayName("an integer has up to 1000 digits whatever its sign, and one more digit is refused")
    void integerLength(final String sign) throws JacksonException {
        final String atTheLimit = sign + digits(1_000);

        assertThat(read("x = " + atTheLimit + "\n").get("x").bigIntegerValue().toString())
                .isEqualTo(atTheLimit.replace("+", ""));
        assertThat(read("x = [" + atTheLimit + "]\n").get("x").get(0).isIntegralNumber()).isTrue();
        assertThatThrownBy(() -> read("x = " + sign + digits(1_001) + "\n")).isInstanceOf(JacksonException.class);
        assertThatThrownBy(() -> read("x = [" + sign + digits(1_042) + "]\n"))
                .isInstanceOf(JacksonException.class);
    }

    @Test
    @DisplayName("MAX_NESTING_DEPTH levels with the table of the document are read on a thread with a small stack, one more is refused")
    void nesting() throws Exception {
        // The table of the document is the first level.
        final int depth = JacksonTomlOps.MAX_NESTING_DEPTH - 1;
        final String atTheLimit = "x = " + "[".repeat(depth) + "1" + "]".repeat(depth) + "\n";
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final AtomicReference<JsonNode> result = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                result.set(read(atTheLimit));
            } catch (final Throwable e) {
                thrown.set(e);
            }
        }, "small-stack", 256L * 1024);
        thread.start();
        thread.join();

        assertThat(thrown.get()).isNull();
        assertThat(result.get().get("x").isArray()).isTrue();
        assertThatThrownBy(() -> read("x = " + "[".repeat(depth + 1) + "1" + "]".repeat(depth + 1) + "\n"))
                .isInstanceOf(JacksonException.class);
        assertThatThrownBy(() -> read("x = " + "{a = ".repeat(depth + 1) + "1" + "}".repeat(depth + 1) + "\n"))
                .isInstanceOf(JacksonException.class);
    }
}
