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

package de.splatgames.aether.datafixers.codec.types;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Numbers that do not fit an integer codec")
class IntegerCodecRangeTest {

    private static final String FORMATS = "de.splatgames.aether.datafixers.codec.types.Formats#all";

    /**
     * Checks that a codec rejects data with a message that contains the given words, such as the name of the codec,
     * but none of the given numbers: the digits are content of the data.
     */
    private static void assertRejected(final Codec<?> codec, final Dynamic<?> data, final String... parts) {
        final String message = codec.parse(data).error().orElseThrow();
        for (final String part : parts) {
            if (part.matches("-?[0-9][0-9.eE+-]*")) {
                assertThat(message).doesNotContain(part);
            } else {
                assertThat(message).contains(part);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("numbers out of range are an error")
    void outOfRange(final String format, final Function<String, Dynamic<?>> json) {
        assertRejected(Codecs.INT, json.apply("5000000000"), "5000000000", "int");
        assertRejected(Codecs.INT, json.apply("2147483648"), "2147483648");
        assertRejected(Codecs.INT, json.apply("-2147483649"), "-2147483649");
        assertRejected(Codecs.BYTE, json.apply("300"), "300", "byte");
        assertRejected(Codecs.SHORT, json.apply("70000"), "70000", "short");
        assertRejected(Codecs.LONG, json.apply("10000000000000000000"), "10000000000000000000", "long");
        assertRejected(Codecs.LONG, json.apply("-9223372036854775809"), "-9223372036854775809");
        assertRejected(Codecs.intRange(0, 100), json.apply("4294967301"), "4294967301");
        assertRejected(Type.INT.codec(), json.apply("1e300"), "int");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("fractions are an error")
    void fractions(final String format, final Function<String, Dynamic<?>> json) {
        assertRejected(Codecs.INT, json.apply("3.9"), "3.9", "int");
        assertRejected(Codecs.LONG, json.apply("-0.5"), "-0.5", "long");
        assertRejected(Codecs.SHORT, json.apply("14.5"), "14.5", "short");
        assertRejected(Codecs.BYTE, json.apply("1e-5"), "byte");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("the limits of each type and whole numbers with a decimal point are accepted")
    void accepted(final String format, final Function<String, Dynamic<?>> json) {
        assertThat(Codecs.INT.parse(json.apply("2147483647")).result()).contains(Integer.MAX_VALUE);
        assertThat(Codecs.INT.parse(json.apply("-2147483648")).result()).contains(Integer.MIN_VALUE);
        assertThat(Codecs.LONG.parse(json.apply("9223372036854775807")).result()).contains(Long.MAX_VALUE);
        assertThat(Codecs.LONG.parse(json.apply("-9223372036854775808")).result()).contains(Long.MIN_VALUE);
        assertThat(Codecs.SHORT.parse(json.apply("32767")).result()).contains(Short.MAX_VALUE);
        assertThat(Codecs.SHORT.parse(json.apply("-32768")).result()).contains(Short.MIN_VALUE);
        assertThat(Codecs.BYTE.parse(json.apply("127")).result()).contains(Byte.MAX_VALUE);
        assertThat(Codecs.BYTE.parse(json.apply("-128")).result()).contains(Byte.MIN_VALUE);
        assertThat(Codecs.INT.parse(json.apply("3.0")).result()).contains(3);
        assertThat(Codecs.INT.parse(json.apply("-0.0")).result()).contains(0);
        assertThat(Codecs.LONG.parse(json.apply("1e3")).result()).contains(1000L);
        assertThat(Codecs.BYTE.parse(json.apply("0")).result()).contains((byte) 0);
    }

    @Test
    @DisplayName("every kind of number is checked")
    void kindsOfNumbers() {
        assertThat(Codecs.INT.parse(SnakeYamlOps.INSTANCE, new BigInteger("5")).result()).contains(5);
        assertThat(Codecs.INT.parse(SnakeYamlOps.INSTANCE, new BigDecimal("5.00")).result()).contains(5);
        assertThat(Codecs.INT.parse(SnakeYamlOps.INSTANCE, 5.0f).result()).contains(5);
        assertThat(Codecs.LONG.parse(SnakeYamlOps.INSTANCE, 9.223372036854775807E18).isError()).isTrue();
        assertThat(Codecs.LONG.parse(SnakeYamlOps.INSTANCE, BigInteger.ONE.shiftLeft(64)).isError()).isTrue();
        assertRejected(Codecs.INT, new Dynamic<>(SnakeYamlOps.INSTANCE, Double.NaN), "not finite");
        assertRejected(Codecs.INT, new Dynamic<>(SnakeYamlOps.INSTANCE, Double.POSITIVE_INFINITY), "not finite");
        assertRejected(Codecs.INT, new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive(Float.NaN)), "not finite");
    }

    @Test
    @Timeout(5)
    @DisplayName("numbers with a very large exponent are answered at once")
    void largeExponents() {
        assertThat(Codecs.LONG.parse(GsonOps.INSTANCE, JsonParser.parseString("1e9999")).isError()).isTrue();
        assertThat(Codecs.LONG.parse(GsonOps.INSTANCE, JsonParser.parseString("-1e-9999")).isError()).isTrue();
        assertThat(Codecs.LONG.parse(SnakeYamlOps.INSTANCE, new BigDecimal("1e2147483647")).isError()).isTrue();
        assertThat(Codecs.LONG.parse(SnakeYamlOps.INSTANCE, new BigDecimal("1e-2147483647")).isError()).isTrue();
        assertThat(Codecs.LONG.parse(SnakeYamlOps.INSTANCE, new BigDecimal("0e2147483647")).result()).contains(0L);
    }

    @Test
    @DisplayName("asInt() still narrows")
    void asIntStillNarrows() {
        assertThat(Formats.gson("14.9").asInt().result()).contains(14);
    }

    @Test
    @DisplayName("floatRange and doubleRange reject NaN when reading and when writing")
    void rangesRejectNaN() {
        final Codec<Float> floats = Codecs.floatRange(0f, 1f);
        final Codec<Double> doubles = Codecs.doubleRange(0d, 1d);

        assertThat(floats.encodeStart(GsonOps.INSTANCE, Float.NaN).error())
                .contains("Value outside of range [0.0, 1.0]");
        assertThat(floats.parse(GsonOps.INSTANCE, new JsonPrimitive(Float.NaN)).error())
                .contains("Value outside of range [0.0, 1.0]");
        assertThat(doubles.encodeStart(GsonOps.INSTANCE, Double.NaN).error())
                .contains("Value outside of range [0.0, 1.0]");
        assertThat(doubles.parse(GsonOps.INSTANCE, new JsonPrimitive(Double.NaN)).error())
                .contains("Value outside of range [0.0, 1.0]");
        assertThat(floats.parse(GsonOps.INSTANCE, new JsonPrimitive(1f)).result()).contains(1f);
        assertThat(doubles.encodeStart(GsonOps.INSTANCE, 0d).isSuccess()).isTrue();
    }
}
