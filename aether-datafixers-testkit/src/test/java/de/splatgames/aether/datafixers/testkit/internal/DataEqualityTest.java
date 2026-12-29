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

package de.splatgames.aether.datafixers.testkit.internal;

import com.google.gson.internal.LazilyParsedNumber;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.testkit.TestData;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Checks the documented rule of {@link DataEquality}: numbers by value and exactly, the special values NaN, the
 * infinities and {@code -0.0}, texts never equal to numbers, and the text of the first difference.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DataEquality")
class DataEqualityTest {

    @NotNull
    static Stream<Arguments> equalNumbers() {
        return Stream.of(
                arguments("int and long", 5, 5L),
                arguments("int and double", 5, 5.0),
                arguments("int and float", 5, 5.0f),
                arguments("int and short", 5, (short) 5),
                arguments("int and byte", 5, (byte) 5),
                arguments("int and BigInteger", 5, BigInteger.valueOf(5)),
                arguments("int and BigDecimal with trailing zeros", 5, new BigDecimal("5.00")),
                arguments("int and BigDecimal with an exponent", 500, new BigDecimal("5E+2")),
                arguments("long and AtomicLong", 7L, new AtomicLong(7)),
                arguments("Gson's parsed number and long", new LazilyParsedNumber("5"), 5L),
                arguments("Gson's parsed decimal and double", new LazilyParsedNumber("2.50"), 2.5),
                arguments("float and double of the same decimal text", 0.1f, 0.1),
                arguments("double and BigDecimal", 0.1, new BigDecimal("0.1")),
                arguments("Long.MAX_VALUE and BigDecimal", Long.MAX_VALUE, new BigDecimal("9223372036854775807.0")),
                arguments("Long.MIN_VALUE and BigInteger", Long.MIN_VALUE, new BigInteger("-9223372036854775808")),
                arguments("1e308 as double and BigDecimal", 1e308, new BigDecimal("1E+308")),
                arguments("smallest double and BigDecimal", Double.MIN_VALUE, new BigDecimal("4.9E-324")),
                arguments("-0.0 and 0.0", -0.0, 0.0),
                arguments("-0.0 and int 0", -0.0, 0),
                arguments("-0.0f and BigDecimal 0.00", -0.0f, new BigDecimal("0.00")),
                arguments("NaN and NaN", Double.NaN, Double.NaN),
                arguments("double NaN and float NaN", Double.NaN, Float.NaN),
                arguments("Gson's parsed NaN and NaN", new LazilyParsedNumber("NaN"), Double.NaN),
                arguments("+inf and +inf", Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY),
                arguments("float +inf and double +inf", Float.POSITIVE_INFINITY, Double.POSITIVE_INFINITY),
                arguments("-inf and -inf", Double.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY));
    }

    @NotNull
    static Stream<Arguments> differentNumbers() {
        return Stream.of(
                arguments("1 and 1.000001", 1, 1.000001),
                arguments("2^53 + 1 as long and 2^53 as double", 9_007_199_254_740_993L, 9_007_199_254_740_992.0),
                arguments("2^53 + 1 and 2^53 as longs", 9_007_199_254_740_993L, 9_007_199_254_740_992L),
                arguments("Long.MAX_VALUE and one less", Long.MAX_VALUE, Long.MAX_VALUE - 1),
                arguments("Long.MAX_VALUE and one more", Long.MAX_VALUE, new BigInteger("9223372036854775808")),
                arguments("30 digits, last one changed", new BigDecimal("123456789012345678901234567890"),
                        new BigDecimal("123456789012345678901234567891")),
                arguments("tiny decimals", new BigDecimal("0.000000000000000000000000000001"),
                        new BigDecimal("0.000000000000000000000000000002")),
                arguments("float 0.1 and its exact binary value", 0.1f,
                        new BigDecimal("0.100000001490116119384765625")),
                arguments("5 and -5", 5, -5L),
                arguments("NaN and 0", Double.NaN, 0),
                arguments("NaN and +inf", Double.NaN, Double.POSITIVE_INFINITY),
                arguments("+inf and -inf", Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY),
                arguments("+inf and Double.MAX_VALUE", Double.POSITIVE_INFINITY, Double.MAX_VALUE),
                arguments("-inf and -1e308", Double.NEGATIVE_INFINITY, new BigDecimal("-1E+308")));
    }

    @Nested
    @DisplayName("sameNumber")
    class SameNumber {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.internal.DataEqualityTest#equalNumbers")
        @DisplayName("is true for two numbers of the same value, in both directions")
        void equalByValue(@NotNull final String name, @NotNull final Number one, @NotNull final Number two) {
            assertAll(
                    () -> assertThat(DataEquality.sameNumber(one, two)).isTrue(),
                    () -> assertThat(DataEquality.sameNumber(two, one)).isTrue());
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.internal.DataEqualityTest#differentNumbers")
        @DisplayName("is false for two numbers of different value, in both directions")
        void differentByValue(@NotNull final String name, @NotNull final Number one, @NotNull final Number two) {
            assertAll(
                    () -> assertThat(DataEquality.sameNumber(one, two)).isFalse(),
                    () -> assertThat(DataEquality.sameNumber(two, one)).isFalse());
        }

        @Test
        @DisplayName("rejects null with the name of the argument")
        @SuppressWarnings("NullAway") // passes null on purpose
        void rejectsNull() {
            assertAll(
                    () -> assertThatThrownBy(() -> DataEquality.sameNumber(null, 1))
                            .isInstanceOf(NullPointerException.class).hasMessage("actual must not be null"),
                    () -> assertThatThrownBy(() -> DataEquality.sameNumber(1, null))
                            .isInstanceOf(NullPointerException.class).hasMessage("expected must not be null"));
        }
    }

    @Nested
    @DisplayName("firstDifference")
    class FirstDifference {

        @Test
        @DisplayName("is null for the same data written with other number classes and another field order")
        void nullForSameData() {
            final Dynamic<?> one = TestData.jacksonJson().object()
                    .put("a", 5).put("b", 2.5).putObject("c", c -> c.put("d", 1L)).build();
            final Dynamic<?> two = TestData.jacksonJson().object()
                    .putObject("c", c -> c.put("d", 1.0)).put("b", 2.5f).put("a", (short) 5).build();
            assertThat(DataEquality.firstDifference(one, two)).isNull();
        }

        @Test
        @DisplayName("names a different number at the root")
        void numberAtRoot() {
            assertThat(DataEquality.firstDifference(TestData.gson().integer(6), TestData.gson().integer(5)))
                    .isEqualTo("at the root: expected the number 5 but was the number 6");
        }

        @Test
        @DisplayName("names a number written as text with both kinds")
        void textIsNoNumber() {
            final Dynamic<?> text = TestData.jacksonJson().object().put("n", "5").build();
            final Dynamic<?> number = TestData.jacksonJson().object().put("n", 5).build();
            assertAll(
                    () -> assertThat(DataEquality.firstDifference(text, number))
                            .isEqualTo("at 'n': expected the number 5 but was the text \"5\""),
                    () -> assertThat(DataEquality.firstDifference(number, text))
                            .isEqualTo("at 'n': expected the text \"5\" but was the number 5"));
        }

        @Test
        @DisplayName("names a boolean that is no number")
        void booleanIsNoNumber() {
            assertThat(DataEquality.firstDifference(TestData.gson().bool(true), TestData.gson().integer(1)))
                    .isEqualTo("at the root: expected the number 1 but was the boolean true");
        }

        @Test
        @DisplayName("names the path of a nested difference in a list")
        void nestedPath() {
            final Dynamic<?> actual = TestData.snakeYaml().object()
                    .putObject("a", a -> a.putInts("b", 1, 2, 4)).build();
            final Dynamic<?> expected = TestData.snakeYaml().object()
                    .putObject("a", a -> a.putLongs("b", 1L, 2L, 3L)).build();
            assertThat(DataEquality.firstDifference(actual, expected))
                    .isEqualTo("at 'a.b[2]': expected the number 3 but was the number 4");
        }

        @Test
        @DisplayName("names a missing field, an unexpected field and a list of another length")
        void structure() {
            final Dynamic<?> empty = TestData.gson().object().build();
            final Dynamic<?> withField = TestData.gson().object().put("x", 1).build();
            assertAll(
                    () -> assertThat(DataEquality.firstDifference(empty, withField))
                            .isEqualTo("at the root: field 'x' is missing"),
                    () -> assertThat(DataEquality.firstDifference(withField, empty))
                            .isEqualTo("at the root: unexpected field 'x'"),
                    () -> assertThat(DataEquality.firstDifference(
                            TestData.gson().object().putInts("l", 1, 2).build(),
                            TestData.gson().object().putInts("l", 1).build()))
                            .isEqualTo("at 'l': expected 1 entry but was 2 entries"),
                    () -> assertThat(DataEquality.firstDifference(
                            TestData.gson().object().putInts("l", 1).build(),
                            TestData.gson().object().put("l", 1).build()))
                            .isEqualTo("at 'l': expected the number 1 but was a list of 1 entry"));
        }

        @Test
        @DisplayName("reads YAML keys as SnakeYamlOps does: the key 1 is the text \"1\"")
        void yamlKeysAsText() {
            final Map<Object, Object> number = new LinkedHashMap<>();
            number.put(1, 5);
            final Map<Object, Object> text = new LinkedHashMap<>();
            text.put("1", 5.0);
            final Map<Object, Object> other = new LinkedHashMap<>();
            other.put(2, 5);
            assertAll(
                    () -> assertThat(DataEquality.firstDifference(new Dynamic<>(SnakeYamlOps.INSTANCE, number),
                            new Dynamic<>(SnakeYamlOps.INSTANCE, text))).isNull(),
                    () -> assertThat(DataEquality.firstDifference(new Dynamic<>(SnakeYamlOps.INSTANCE, number),
                            new Dynamic<>(SnakeYamlOps.INSTANCE, other)))
                            .isEqualTo("at the root: field '2' is missing"));
        }

        @Test
        @DisplayName("compares a YAML map whose keys clash as text with equals")
        void clashingYamlKeys() {
            final Map<Object, Object> clash = new LinkedHashMap<>();
            clash.put(1, 5);
            clash.put("1", 6);
            final Map<Object, Object> same = new LinkedHashMap<>(clash);
            final Map<Object, Object> empty = new LinkedHashMap<>();
            assertAll(
                    () -> assertThat(DataEquality.equal(new Dynamic<>(SnakeYamlOps.INSTANCE, clash),
                            new Dynamic<>(SnakeYamlOps.INSTANCE, same))).isTrue(),
                    () -> assertThat(DataEquality.equal(new Dynamic<>(SnakeYamlOps.INSTANCE, clash),
                            new Dynamic<>(SnakeYamlOps.INSTANCE, empty))).isFalse());
        }

        @Test
        @DisplayName("compares data of two formats")
        void acrossFormats() {
            final Dynamic<?> gson = TestData.gson().object().put("n", 5).putStrings("s", "a").build();
            final Dynamic<?> yaml = new Dynamic<>(SnakeYamlOps.INSTANCE,
                    Map.of("n", new BigDecimal("5.0"), "s", List.of("a")));
            assertAll(
                    () -> assertThat(DataEquality.equal(gson, yaml)).isTrue(),
                    () -> assertThat(DataEquality.equal(yaml, gson)).isTrue(),
                    () -> assertThat(DataEquality.equal(gson,
                            new Dynamic<>(JacksonJsonOps.INSTANCE, JacksonJsonOps.INSTANCE.createInt(5)))).isFalse());
        }

        @Test
        @DisplayName("rejects null with the name of the argument")
        @SuppressWarnings("NullAway") // passes null on purpose
        void rejectsNull() {
            final Dynamic<?> value = new Dynamic<>(GsonOps.INSTANCE, GsonOps.INSTANCE.createInt(1));
            assertAll(
                    () -> assertThatThrownBy(() -> DataEquality.firstDifference(null, value))
                            .isInstanceOf(NullPointerException.class).hasMessage("actual must not be null"),
                    () -> assertThatThrownBy(() -> DataEquality.firstDifference(value, null))
                            .isInstanceOf(NullPointerException.class).hasMessage("expected must not be null"));
        }
    }

    @Nested
    @DisplayName("sameValue")
    class SameValue {

        @Test
        @DisplayName("compares two Dynamic values by their data and everything else with equals")
        void dynamicByDataOthersByEquals() {
            assertAll(
                    () -> assertThat(DataEquality.sameValue(TestData.gson().integer(5),
                            TestData.gson().longValue(5L))).isTrue(),
                    () -> assertThat(DataEquality.sameValue(TestData.gson().integer(5),
                            TestData.gson().string("5"))).isFalse(),
                    () -> assertThat(DataEquality.sameValue("a", "a")).isTrue(),
                    () -> assertThat(DataEquality.sameValue(5, 5L)).isFalse(),
                    () -> assertThat(DataEquality.sameValue(null, null)).isTrue(),
                    () -> assertThat(DataEquality.sameValue(TestData.gson().integer(5), 5)).isFalse());
        }
    }
}
