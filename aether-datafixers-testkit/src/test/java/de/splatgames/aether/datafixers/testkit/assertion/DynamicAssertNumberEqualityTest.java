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

package de.splatgames.aether.datafixers.testkit.assertion;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.testkit.TestData;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import de.splatgames.aether.datafixers.testkit.harness.MigrationTester;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Checks in each of the six formats that the testkit compares numbers by value: {@code isEqualTo}, the integer
 * checks, {@code DataFixTester.verify}, {@code MigrationTester.verify} and {@code DataResultAssert.hasValue}.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Numbers compare by value in all six formats")
class DynamicAssertNumberEqualityTest {

    private static final TypeReference TYPE = new TypeReference("data");

    @NotNull
    static Stream<String> formats() {
        return Tree.formatNames();
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private static DynamicOps<Object> ops(@NotNull final String format) {
        return (DynamicOps<Object>) Objects.requireNonNull(Tree.FORMATS.get(format), format);
    }

    /**
     * Builds {@code {"n": <number>}} in a format.
     */
    @NotNull
    private static Dynamic<Object> field(@NotNull final DynamicOps<Object> ops,
                                         @NotNull final Function<DynamicOps<Object>, Object> number) {
        return new Dynamic<>(ops, ops.set(ops.emptyMap(), "n", number.apply(ops)));
    }

    @Nested
    @DisplayName("isEqualTo")
    class IsEqualTo {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("passes for 5 as int, long, short, byte, float, double, BigInteger and BigDecimal 5.00")
        void fiveInEveryNumberClass(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            final Dynamic<Object> expected = field(ops, o -> o.createInt(5));
            final Stream<Function<DynamicOps<Object>, Object>> kinds = Stream.of(
                    o -> o.createLong(5L), o -> o.createShort((short) 5), o -> o.createByte((byte) 5),
                    o -> o.createFloat(5.0f), o -> o.createDouble(5.0), o -> o.createNumeric(BigInteger.valueOf(5)),
                    o -> o.createNumeric(new BigDecimal("5.00")));
            kinds.forEach(kind -> assertAll(
                    () -> assertThat(field(ops, kind)).isEqualTo(expected),
                    () -> assertThat(expected).isEqualTo(field(ops, kind))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("fails for 1 and 1.000001 and names the field")
        void oneAndAMillionth(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertThatThrownBy(() -> assertThat(field(ops, o -> o.createInt(1)))
                    .isEqualTo(field(ops, o -> o.createDouble(1.000001))))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageEndingWith(String.format(
                            "%nFirst difference at 'n': expected the number 1.000001 but was the number 1"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("fails for two longs above 2^53 that differ by one, which are the same double")
        void longsAboveTwoToFiftyThree(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertAll(
                    () -> assertThatThrownBy(() -> assertThat(field(ops, o -> o.createLong(9_007_199_254_740_993L)))
                            .isEqualTo(field(ops, o -> o.createLong(9_007_199_254_740_992L))))
                            .isInstanceOf(AssertionError.class)
                            .hasMessageEndingWith("expected the number 9007199254740992 but was the number "
                                    + "9007199254740993"),
                    () -> assertThatThrownBy(() -> assertThat(field(ops, o -> o.createLong(9_007_199_254_740_993L)))
                            .isEqualTo(field(ops, o -> o.createDouble(9_007_199_254_740_992.0))))
                            .isInstanceOf(AssertionError.class),
                    () -> assertThat(field(ops, o -> o.createLong(Long.MAX_VALUE)))
                            .isEqualTo(field(ops, o -> o.createNumeric(new BigDecimal("9223372036854775807.0")))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("treats NaN as equal to NaN, an infinity as equal to the same infinity, and -0.0 as 0")
        void specialValues(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertAll(
                    () -> assertThat(field(ops, o -> o.createDouble(Double.NaN)))
                            .isEqualTo(field(ops, o -> o.createFloat(Float.NaN))),
                    () -> assertThat(field(ops, o -> o.createDouble(Double.POSITIVE_INFINITY)))
                            .isEqualTo(field(ops, o -> o.createFloat(Float.POSITIVE_INFINITY))),
                    () -> assertThat(field(ops, o -> o.createDouble(-0.0)))
                            .isEqualTo(field(ops, o -> o.createInt(0))),
                    () -> assertThatThrownBy(() -> assertThat(field(ops, o -> o.createDouble(Double.NaN)))
                            .isEqualTo(field(ops, o -> o.createInt(0))))
                            .isInstanceOf(AssertionError.class)
                            .hasMessageEndingWith("expected the number 0 but was the number NaN"),
                    () -> assertThatThrownBy(() -> assertThat(field(ops, o -> o.createDouble(Double.NEGATIVE_INFINITY)))
                            .isEqualTo(field(ops, o -> o.createDouble(Double.POSITIVE_INFINITY))))
                            .isInstanceOf(AssertionError.class)
                            .hasMessageEndingWith("expected the number Infinity but was the number -Infinity"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("fails for the text \"5\" against the number 5")
        void textIsNoNumber(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertThatThrownBy(() -> assertThat(field(ops, o -> o.createString("5")))
                    .isEqualTo(field(ops, o -> o.createInt(5))))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageEndingWith("First difference at 'n': expected the number 5 but was the text \"5\"");
        }

        @Test
        @DisplayName("shows both values and the first difference in its message")
        void message() {
            final Dynamic<JsonNode> actual = TestData.jacksonJson().object().put("n", 1).build();
            final Dynamic<JsonNode> expected = TestData.jacksonJson().object().put("n", 1.000001).build();
            assertThatThrownBy(() -> assertThat(actual).isEqualTo(expected))
                    .isInstanceOf(AssertionError.class)
                    .hasMessage(String.format("Expected to be equal to:%n  {\"n\":1.000001}%nbut was:%n  {\"n\":1}%n"
                            + "First difference at 'n': expected the number 1.000001 but was the number 1"));
        }
    }

    @Nested
    @DisplayName("integer checks")
    class IntegerChecks {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("hasLongValue is exact above 2^53 and accepts BigDecimal with trailing zeros")
        void longValueIsExact(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertAll(
                    () -> assertThat(new Dynamic<>(ops, ops.createNumeric(new BigDecimal("9007199254740993.00"))))
                            .hasLongValue(9_007_199_254_740_993L),
                    () -> assertThatThrownBy(() -> assertThat(
                                    new Dynamic<>(ops, ops.createLong(9_007_199_254_740_992L)))
                            .hasLongValue(9_007_199_254_740_993L))
                            .isInstanceOf(AssertionError.class)
                            .hasMessage("Expected to be 9007199254740993 but was 9007199254740992"),
                    () -> assertThatThrownBy(() -> assertThat(new Dynamic<>(ops, ops.createDouble(Double.NaN)))
                            .hasIntValue(0))
                            .isInstanceOf(AssertionError.class)
                            .hasMessage("Expected to be 0 but was NaN"));
        }
    }

    @Nested
    @DisplayName("harnesses and result checks")
    class Harnesses {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("DataFixTester.verify passes when the fix writes 5L and the expectation holds 5")
        void dataFixTester(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertThatCode(() -> DataFixTester.forFix(QuickFix.<Object>simple("widen", 1, 2,
                            dynamic -> dynamic.set("n", dynamic.createLong(5L))))
                    .forType(TYPE)
                    .withInput(field(ops, o -> o.createInt(1)))
                    .expectOutput(field(ops, o -> o.createInt(5)))
                    .verify()).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertNumberEqualityTest#formats")
        @DisplayName("MigrationTester.verify passes for 5.0 against 5 and fails for 6, naming the field")
        void migrationTester(@NotNull final String format) {
            final DynamicOps<Object> ops = ops(format);
            assertAll(
                    () -> assertThatCode(() -> migrate(ops, 5)).doesNotThrowAnyException(),
                    () -> assertThatThrownBy(() -> migrate(ops, 6))
                            .isInstanceOf(AssertionError.class)
                            .hasMessageStartingWith(String.format(
                                    "Migration from v1 to v2 did not produce expected output.%nExpected:%n  "))
                            .hasMessageEndingWith(String.format(
                                    "%nFirst difference at 'n': expected the number 6 but was the number 5.0")));
        }

        private void migrate(@NotNull final DynamicOps<Object> ops, final int expected) {
            MigrationTester.withFixes(setup -> setup.addFix(TYPE, QuickFix.<Object>simple("widen", 1, 2,
                            dynamic -> dynamic.set("n", dynamic.createDouble(5.0)))))
                    .forType(TYPE)
                    .withInput(field(ops, o -> o.createInt(1)))
                    .from(1).to(2)
                    .expectOutput(field(ops, o -> o.createInt(expected)))
                    .verify();
        }

        @Test
        @DisplayName("DataResultAssert.hasValue compares a Dynamic value by its data")
        void dataResultValue() {
            final DataResult<Dynamic<JsonElement>> result = DataResult.success(TestData.gson().longValue(5L));
            assertAll(
                    () -> assertThat(result).hasValue(TestData.gson().integer(5)),
                    () -> assertThatThrownBy(() -> assertThat(result).hasValue(TestData.gson().string("5")))
                            .isInstanceOf(AssertionError.class));
        }
    }
}
