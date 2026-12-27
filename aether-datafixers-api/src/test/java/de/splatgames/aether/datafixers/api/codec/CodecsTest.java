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

package de.splatgames.aether.datafixers.api.codec;

import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link Codecs}.
 */
@DisplayName("Codecs")
class CodecsTest {

    private final TestOps ops = TestOps.INSTANCE;

    @Nested
    @DisplayName("BOOL Codec")
    class BoolCodec {

        @Test
        @DisplayName("encodes true")
        void encodesTrue() {
            final DataResult<Object> result = Codecs.BOOL.encodeStart(ops, true);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(true);
        }

        @Test
        @DisplayName("encodes false")
        void encodesFalse() {
            final DataResult<Object> result = Codecs.BOOL.encodeStart(ops, false);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(false);
        }

        @Test
        @DisplayName("decodes true")
        void decodesTrue() {
            final DataResult<Boolean> result = Codecs.BOOL.parse(ops, true);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(true);
        }

        @Test
        @DisplayName("decodes false")
        void decodesFalse() {
            final DataResult<Boolean> result = Codecs.BOOL.parse(ops, false);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(false);
        }

        @Test
        @DisplayName("fails to decode non-boolean")
        void failsToDecodeNonBoolean() {
            final DataResult<Boolean> result = Codecs.BOOL.parse(ops, "not a boolean");

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("INT Codec")
    class IntCodec {

        @Test
        @DisplayName("encodes positive integer")
        void encodesPositiveInteger() {
            final DataResult<Object> result = Codecs.INT.encodeStart(ops, 42);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(42);
        }

        @Test
        @DisplayName("encodes negative integer")
        void encodesNegativeInteger() {
            final DataResult<Object> result = Codecs.INT.encodeStart(ops, -100);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(-100);
        }

        @Test
        @DisplayName("encodes zero")
        void encodesZero() {
            final DataResult<Object> result = Codecs.INT.encodeStart(ops, 0);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(0);
        }

        @Test
        @DisplayName("decodes integer")
        void decodesInteger() {
            final DataResult<Integer> result = Codecs.INT.parse(ops, 42);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(42);
        }

        @Test
        @DisplayName("decodes from double")
        void decodesFromDouble() {
            final DataResult<Integer> result = Codecs.INT.parse(ops, 42.0);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(42);
        }

        @Test
        @DisplayName("fails to decode non-number")
        void failsToDecodeNonNumber() {
            final DataResult<Integer> result = Codecs.INT.parse(ops, "not a number");

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("LONG Codec")
    class LongCodec {

        @Test
        @DisplayName("encodes long value")
        void encodesLongValue() {
            final DataResult<Object> result = Codecs.LONG.encodeStart(ops, 9876543210L);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(9876543210L);
        }

        @Test
        @DisplayName("decodes long value")
        void decodesLongValue() {
            final DataResult<Long> result = Codecs.LONG.parse(ops, 9876543210L);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(9876543210L);
        }
    }

    @Nested
    @DisplayName("FLOAT Codec")
    class FloatCodec {

        @Test
        @DisplayName("encodes float value")
        void encodesFloatValue() {
            final DataResult<Object> result = Codecs.FLOAT.encodeStart(ops, 3.14f);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).isInstanceOf(Number.class);
        }

        @Test
        @DisplayName("decodes float value")
        void decodesFloatValue() {
            final DataResult<Float> result = Codecs.FLOAT.parse(ops, 3.14f);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).isCloseTo(3.14f, org.assertj.core.api.Assertions.within(0.001f));
        }
    }

    @Nested
    @DisplayName("DOUBLE Codec")
    class DoubleCodec {

        @Test
        @DisplayName("encodes double value")
        void encodesDoubleValue() {
            final DataResult<Object> result = Codecs.DOUBLE.encodeStart(ops, 3.14159265358979);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(3.14159265358979);
        }

        @Test
        @DisplayName("decodes double value")
        void decodesDoubleValue() {
            final DataResult<Double> result = Codecs.DOUBLE.parse(ops, 3.14159265358979);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(3.14159265358979);
        }
    }

    @Nested
    @DisplayName("BYTE Codec")
    class ByteCodec {

        @Test
        @DisplayName("encodes byte value")
        void encodesByteValue() {
            final DataResult<Object> result = Codecs.BYTE.encodeStart(ops, (byte) 127);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).isInstanceOf(Number.class);
        }

        @Test
        @DisplayName("decodes byte value")
        void decodesByteValue() {
            final DataResult<Byte> result = Codecs.BYTE.parse(ops, (byte) 127);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains((byte) 127);
        }
    }

    @Nested
    @DisplayName("SHORT Codec")
    class ShortCodec {

        @Test
        @DisplayName("encodes short value")
        void encodesShortValue() {
            final DataResult<Object> result = Codecs.SHORT.encodeStart(ops, (short) 32767);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).isInstanceOf(Number.class);
        }

        @Test
        @DisplayName("decodes short value")
        void decodesShortValue() {
            final DataResult<Short> result = Codecs.SHORT.parse(ops, (short) 32767);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains((short) 32767);
        }
    }

    @Nested
    @DisplayName("STRING Codec")
    class StringCodec {

        @Test
        @DisplayName("encodes string value")
        void encodesStringValue() {
            final DataResult<Object> result = Codecs.STRING.encodeStart(ops, "Hello, World!");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("Hello, World!");
        }

        @Test
        @DisplayName("encodes empty string")
        void encodesEmptyString() {
            final DataResult<Object> result = Codecs.STRING.encodeStart(ops, "");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("");
        }

        @Test
        @DisplayName("decodes string value")
        void decodesStringValue() {
            final DataResult<String> result = Codecs.STRING.parse(ops, "Hello, World!");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("Hello, World!");
        }

        @Test
        @DisplayName("fails to decode non-string")
        void failsToDecodeNonString() {
            final DataResult<String> result = Codecs.STRING.parse(ops, 42);

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("list() Codec")
    class ListCodec {

        @Test
        @DisplayName("encodes list of strings")
        void encodesListOfStrings() {
            final Codec<List<String>> listCodec = Codecs.list(Codecs.STRING);
            final List<String> input = List.of("Alice", "Bob", "Charlie");

            final DataResult<Object> result = listCodec.encodeStart(ops, input);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).isInstanceOf(List.class);
            @SuppressWarnings("unchecked") final List<Object> encoded = (List<Object>) result.result().orElseThrow();
            assertThat(encoded).containsExactly("Alice", "Bob", "Charlie");
        }

        @Test
        @DisplayName("encodes empty list")
        void encodesEmptyList() {
            final Codec<List<String>> listCodec = Codecs.list(Codecs.STRING);

            final DataResult<Object> result = listCodec.encodeStart(ops, List.of());

            assertThat(result.isSuccess()).isTrue();
            @SuppressWarnings("unchecked") final List<Object> encoded = (List<Object>) result.result().orElseThrow();
            assertThat(encoded).isEmpty();
        }

        @Test
        @DisplayName("decodes list of integers")
        void decodesListOfIntegers() {
            final Codec<List<Integer>> listCodec = Codecs.list(Codecs.INT);
            final List<Object> input = List.of(1, 2, 3);

            final DataResult<List<Integer>> result = listCodec.parse(ops, input);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("decodes empty list")
        void decodesEmptyList() {
            final Codec<List<String>> listCodec = Codecs.list(Codecs.STRING);

            final DataResult<List<String>> result = listCodec.parse(ops, List.of());

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).isEmpty();
        }
    }

    @Nested
    @DisplayName("optional() Codec")
    class OptionalCodec {

        @Test
        @DisplayName("encodes present value")
        void encodesPresentValue() {
            final Codec<Optional<String>> optCodec = Codecs.optional(Codecs.STRING);

            final DataResult<Object> result = optCodec.encodeStart(ops, Optional.of("hello"));

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("hello");
        }

        @Test
        @DisplayName("encodes empty optional")
        void encodesEmptyOptional() {
            final Codec<Optional<String>> optCodec = Codecs.optional(Codecs.STRING);

            final DataResult<Object> result = optCodec.encodeStart(ops, Optional.empty());

            assertThat(result.isSuccess()).isTrue();
            // Empty encodes to ops.empty() which is null in TestOps
        }

        @Test
        @DisplayName("decodes present value")
        void decodesPresentValue() {
            final Codec<Optional<String>> optCodec = Codecs.optional(Codecs.STRING);

            final DataResult<Optional<String>> result = optCodec.parse(ops, "hello");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow()).contains("hello");
        }

        @Test
        @DisplayName("decodes the missing value to empty")
        void decodesMissingValueToEmpty() {
            final Codec<Optional<String>> optCodec = Codecs.optional(Codecs.STRING);

            final DataResult<Optional<String>> result = optCodec.parse(ops, ops.empty());

            assertThat(result.result()).contains(Optional.empty());
        }

        @Test
        @DisplayName("returns the error of the base codec for a value of the wrong type")
        void returnsErrorForWrongValue() {
            final Codec<Optional<String>> optCodec = Codecs.optional(Codecs.STRING);

            final DataResult<Optional<String>> result = optCodec.parse(ops, 42);

            assertThat(result.error()).isEqualTo(Codecs.STRING.parse(ops, 42).error());
        }
    }

    @Nested
    @DisplayName("either() Codec")
    class EitherCodec {

        private final Codec<Either<String, Integer>> eitherCodec = Codecs.either(Codecs.STRING, Codecs.INT);

        @Test
        @DisplayName("encodes left value")
        void encodesLeftValue() {
            final DataResult<Object> result = eitherCodec.encodeStart(ops, Either.left("hello"));

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("hello");
        }

        @Test
        @DisplayName("encodes right value")
        void encodesRightValue() {
            final DataResult<Object> result = eitherCodec.encodeStart(ops, Either.right(42));

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(42);
        }

        @Test
        @DisplayName("decodes string as left")
        void decodesStringAsLeft() {
            final DataResult<Either<String, Integer>> result = eitherCodec.parse(ops, "hello");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow().isLeft()).isTrue();
            assertThat(result.result().orElseThrow().left()).contains("hello");
        }

        @Test
        @DisplayName("decodes integer as right when string fails")
        void decodesIntegerAsRight() {
            // First create a situation where left codec fails
            final Codec<Either<Integer, String>> intOrString = Codecs.either(Codecs.INT, Codecs.STRING);

            final DataResult<Either<Integer, String>> result = intOrString.parse(ops, "hello");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result().orElseThrow().isRight()).isTrue();
            assertThat(result.result().orElseThrow().right()).contains("hello");
        }

        @Test
        @DisplayName("fails when neither codec matches")
        void failsWhenNeitherMatches() {
            final Codec<Either<Integer, Integer>> intOrInt = Codecs.either(Codecs.INT, Codecs.INT);

            final DataResult<Either<Integer, Integer>> result = intOrInt.parse(ops, "not a number");

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("pair() Codec")
    class PairCodec {

        @Test
        @DisplayName("encodes and decodes a pair of fields")
        void encodesPair() {
            final Codec<Pair<String, Integer>> pairCodec =
                    Codecs.pair(Codecs.STRING.fieldOf("text").codec(), Codecs.INT.fieldOf("number").codec());
            final Pair<String, Integer> input = Pair.of("hello", 42);

            final DataResult<Object> result = pairCodec.encodeStart(ops, input);

            assertThat(result.result()).contains(java.util.Map.of("text", "hello", "number", 42));
            assertThat(result.flatMap(value -> pairCodec.parse(ops, value)).result()).contains(input);
        }

        @Test
        @DisplayName("does not encode two primitives, one of them would be lost")
        void rejectsPairOfPrimitives() {
            final Codec<Pair<String, String>> pairCodec = Codecs.pair(Codecs.STRING, Codecs.STRING);

            final DataResult<Object> encoded = pairCodec.encodeStart(ops, Pair.of("first", "second"));

            assertThat(encoded.error().orElseThrow()).contains("first").contains("second");
        }
    }

    @Nested
    @DisplayName("intRange() Codec")
    class IntRangeCodec {

        private final Codec<Integer> ageCodec = Codecs.intRange(0, 150);

        @Test
        @DisplayName("encodes value in range")
        void encodesValueInRange() {
            final DataResult<Object> result = ageCodec.encodeStart(ops, 25);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(25);
        }

        @Test
        @DisplayName("encodes minimum value")
        void encodesMinimumValue() {
            final DataResult<Object> result = ageCodec.encodeStart(ops, 0);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(0);
        }

        @Test
        @DisplayName("encodes maximum value")
        void encodesMaximumValue() {
            final DataResult<Object> result = ageCodec.encodeStart(ops, 150);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(150);
        }

        @Test
        @DisplayName("fails to encode below minimum")
        void failsToEncodeBelowMinimum() {
            final DataResult<Object> result = ageCodec.encodeStart(ops, -1);

            assertThat(result.isError()).isTrue();
            assertThat(result.error().orElse("")).contains("outside of range");
        }

        @Test
        @DisplayName("fails to encode above maximum")
        void failsToEncodeAboveMaximum() {
            final DataResult<Object> result = ageCodec.encodeStart(ops, 200);

            assertThat(result.isError()).isTrue();
            assertThat(result.error().orElse("")).contains("outside of range");
        }

        @Test
        @DisplayName("decodes value in range")
        void decodesValueInRange() {
            final DataResult<Integer> result = ageCodec.parse(ops, 50);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(50);
        }

        @Test
        @DisplayName("fails to decode below minimum")
        void failsToDecodeBelowMinimum() {
            final DataResult<Integer> result = ageCodec.parse(ops, -10);

            assertThat(result.isError()).isTrue();
        }

        @Test
        @DisplayName("fails to decode above maximum")
        void failsToDecodeAboveMaximum() {
            final DataResult<Integer> result = ageCodec.parse(ops, 300);

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("floatRange() Codec")
    class FloatRangeCodec {

        private final Codec<Float> percentageCodec = Codecs.floatRange(0.0f, 1.0f);

        @Test
        @DisplayName("encodes value in range")
        void encodesValueInRange() {
            final DataResult<Object> result = percentageCodec.encodeStart(ops, 0.5f);

            assertThat(result.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("fails to encode out of range")
        void failsToEncodeOutOfRange() {
            final DataResult<Object> result = percentageCodec.encodeStart(ops, 1.5f);

            assertThat(result.isError()).isTrue();
        }

        @Test
        @DisplayName("decodes value in range")
        void decodesValueInRange() {
            final DataResult<Float> result = percentageCodec.parse(ops, 0.75f);

            assertThat(result.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("fails to decode out of range")
        void failsToDecodeOutOfRange() {
            final DataResult<Float> result = percentageCodec.parse(ops, -0.5f);

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("doubleRange() Codec")
    class DoubleRangeCodec {

        private final Codec<Double> latitudeCodec = Codecs.doubleRange(-90.0, 90.0);

        @Test
        @DisplayName("encodes value in range")
        void encodesValueInRange() {
            final DataResult<Object> result = latitudeCodec.encodeStart(ops, 51.5074);

            assertThat(result.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("fails to encode out of range")
        void failsToEncodeOutOfRange() {
            final DataResult<Object> result = latitudeCodec.encodeStart(ops, 100.0);

            assertThat(result.isError()).isTrue();
        }

        @Test
        @DisplayName("decodes value in range")
        void decodesValueInRange() {
            final DataResult<Double> result = latitudeCodec.parse(ops, -45.0);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains(-45.0);
        }

        @Test
        @DisplayName("fails to decode out of range")
        void failsToDecodeOutOfRange() {
            final DataResult<Double> result = latitudeCodec.parse(ops, -100.0);

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("nonEmptyString() Codec")
    class NonEmptyStringCodec {

        private final Codec<String> nonEmptyCodec = Codecs.nonEmptyString();

        @Test
        @DisplayName("encodes non-empty string")
        void encodesNonEmptyString() {
            final DataResult<Object> result = nonEmptyCodec.encodeStart(ops, "hello");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("hello");
        }

        @Test
        @DisplayName("fails to encode empty string")
        void failsToEncodeEmptyString() {
            final DataResult<Object> result = nonEmptyCodec.encodeStart(ops, "");

            assertThat(result.isError()).isTrue();
            assertThat(result.error().orElse("")).contains("cannot be empty");
        }

        @Test
        @DisplayName("decodes non-empty string")
        void decodesNonEmptyString() {
            final DataResult<String> result = nonEmptyCodec.parse(ops, "world");

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.result()).contains("world");
        }

        @Test
        @DisplayName("fails to decode empty string")
        void failsToDecodeEmptyString() {
            final DataResult<String> result = nonEmptyCodec.parse(ops, "");

            assertThat(result.isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("Round-trip Tests")
    class RoundTripTests {

        @Test
        @DisplayName("INT round-trip")
        void intRoundTrip() {
            final int original = 42;
            final DataResult<Object> encoded = Codecs.INT.encodeStart(ops, original);
            final DataResult<Integer> decoded = encoded.flatMap(e -> Codecs.INT.parse(ops, e));

            assertThat(decoded.result()).contains(original);
        }

        @Test
        @DisplayName("STRING round-trip")
        void stringRoundTrip() {
            final String original = "Hello, World!";
            final DataResult<Object> encoded = Codecs.STRING.encodeStart(ops, original);
            final DataResult<String> decoded = encoded.flatMap(e -> Codecs.STRING.parse(ops, e));

            assertThat(decoded.result()).contains(original);
        }

        @Test
        @DisplayName("BOOL round-trip")
        void boolRoundTrip() {
            final boolean original = true;
            final DataResult<Object> encoded = Codecs.BOOL.encodeStart(ops, original);
            final DataResult<Boolean> decoded = encoded.flatMap(e -> Codecs.BOOL.parse(ops, e));

            assertThat(decoded.result()).contains(original);
        }

        @Test
        @DisplayName("list round-trip")
        void listRoundTrip() {
            final Codec<List<String>> listCodec = Codecs.list(Codecs.STRING);
            final List<String> original = List.of("Alice", "Bob", "Charlie");

            final DataResult<Object> encoded = listCodec.encodeStart(ops, original);
            final DataResult<List<String>> decoded = encoded.flatMap(e -> listCodec.parse(ops, e));

            assertThat(decoded.result().orElseThrow()).containsExactlyElementsOf(original);
        }
    }

    @Nested
    @DisplayName("integer codecs at the edges")
    class IntegerEdges {

        private final TestOps ops = TestOps.INSTANCE;

        @NotNull
        static Stream<Arguments> accepted() {
            return Stream.of(
                    Arguments.of("int max", Codecs.INT, Integer.MAX_VALUE, Integer.MAX_VALUE),
                    Arguments.of("int min", Codecs.INT, Integer.MIN_VALUE, Integer.MIN_VALUE),
                    Arguments.of("int from long max of int", Codecs.INT, (long) Integer.MAX_VALUE, Integer.MAX_VALUE),
                    Arguments.of("int from whole double", Codecs.INT, 42.0, 42),
                    Arguments.of("int from negative zero", Codecs.INT, -0.0, 0),
                    Arguments.of("int from BigDecimal 1E+2", Codecs.INT, new BigDecimal("1E+2"), 100),
                    Arguments.of("int from BigDecimal 7.000", Codecs.INT, new BigDecimal("7.000"), 7),
                    Arguments.of("int from BigInteger", Codecs.INT, BigInteger.valueOf(-5), -5),
                    Arguments.of("long max", Codecs.LONG, Long.MAX_VALUE, Long.MAX_VALUE),
                    Arguments.of("long min", Codecs.LONG, Long.MIN_VALUE, Long.MIN_VALUE),
                    Arguments.of("long from 2^53 + 1 as BigDecimal", Codecs.LONG,
                            new BigDecimal("9007199254740993"), 9_007_199_254_740_993L),
                    Arguments.of("long from -2^63 as double", Codecs.LONG, -9.223372036854775808E18, Long.MIN_VALUE),
                    Arguments.of("byte max", Codecs.BYTE, 127, (byte) 127),
                    Arguments.of("byte min", Codecs.BYTE, -128, (byte) -128),
                    Arguments.of("short max", Codecs.SHORT, 32_767, (short) 32_767),
                    Arguments.of("short min", Codecs.SHORT, -32_768, (short) -32_768)
            );
        }

        @NotNull
        static Stream<Arguments> rejected() {
            return Stream.of(
                    Arguments.of(Codecs.INT, 2_147_483_648L, "Number 2147483648 is out of range for int"),
                    Arguments.of(Codecs.INT, -2_147_483_649L, "Number -2147483649 is out of range for int"),
                    Arguments.of(Codecs.INT, 1.5, "Number 1.5 has a fraction and is not a valid int"),
                    Arguments.of(Codecs.INT, 1e-300, "Number 1.0E-300 has a fraction and is not a valid int"),
                    Arguments.of(Codecs.INT, Double.NaN, "Number NaN is not a valid int"),
                    Arguments.of(Codecs.INT, Double.POSITIVE_INFINITY, "Number Infinity is not a valid int"),
                    Arguments.of(Codecs.INT, Float.NEGATIVE_INFINITY, "Number -Infinity is not a valid int"),
                    Arguments.of(Codecs.INT, new BigDecimal("1e-999999999"),
                            "Number 1E-999999999 has a fraction and is not a valid int"),
                    Arguments.of(Codecs.INT, new BigDecimal("1e999999999"),
                            "Number 1E+999999999 is out of range for int"),
                    Arguments.of(Codecs.LONG, 9.223372036854775807E18,
                            "Number 9.223372036854776E18 is out of range for long"),
                    Arguments.of(Codecs.LONG, new BigInteger("9223372036854775808"),
                            "Number 9223372036854775808 is out of range for long"),
                    Arguments.of(Codecs.LONG, 1e308, "Number 1.0E308 is out of range for long"),
                    Arguments.of(Codecs.BYTE, 128, "Number 128 is out of range for byte"),
                    Arguments.of(Codecs.BYTE, -129, "Number -129 is out of range for byte"),
                    Arguments.of(Codecs.SHORT, 32_768, "Number 32768 is out of range for short"),
                    Arguments.of(Codecs.SHORT, 0.25f, "Number 0.25 has a fraction and is not a valid short")
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("accepted")
        @DisplayName("accepts whole numbers in range, whatever Number class holds them")
        void acceptsWholeNumbers(@NotNull final String name, @NotNull final Codec<?> codec, @NotNull final Number input,
                                 @NotNull final Object expected) {
            assertThat(codec.parse(this.ops, input).result().map(Object.class::cast)).contains(expected);
        }

        @ParameterizedTest(name = "{1} with {0}")
        @MethodSource("rejected")
        @DisplayName("rejects numbers out of range, with a fraction, NaN and the infinities with a clear message")
        void rejectsOthers(@NotNull final Codec<?> codec, @NotNull final Number input, @NotNull final String message) {
            assertThat(codec.parse(this.ops, input).error()).contains(message);
        }

        @Test
        @DisplayName("a value read as an integer is written back as the same integer")
        void roundTripsEdges() {
            for (final long value : new long[]{Long.MIN_VALUE, Long.MAX_VALUE, 0L, -1L, 1L << 53, (1L << 53) + 1}) {
                assertThat(Codecs.LONG.encodeStart(this.ops, value)
                        .flatMap(e -> Codecs.LONG.parse(this.ops, e)).result()).contains(value);
            }
        }
    }

    @Nested
    @DisplayName("floating point codecs at the edges")
    class FloatingEdges {

        private final TestOps ops = TestOps.INSTANCE;

        @Test
        @DisplayName("FLOAT narrows a double with floatValue, as documented: too large becomes infinity")
        void floatNarrows() {
            assertThat(Codecs.FLOAT.parse(this.ops, 1e300).result()).contains(Float.POSITIVE_INFINITY);
            assertThat(Codecs.FLOAT.parse(this.ops, 1e-300).result()).contains(0.0f);
            assertThat(Codecs.FLOAT.parse(this.ops, 0.1).result()).contains(0.1f);
        }

        @Test
        @DisplayName("FLOAT and DOUBLE keep negative zero, NaN, the infinities and the extreme values")
        void keepSpecialValues() {
            for (final double value : new double[]{-0.0, Double.NaN, Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY, Double.MAX_VALUE, Double.MIN_VALUE, 1e308}) {
                assertThat(Codecs.DOUBLE.encodeStart(this.ops, value)
                        .flatMap(e -> Codecs.DOUBLE.parse(this.ops, e)).result())
                        .as("%s", value).contains(value);
            }
            for (final float value : new float[]{-0.0f, Float.NaN, Float.MAX_VALUE, Float.MIN_VALUE}) {
                assertThat(Codecs.FLOAT.encodeStart(this.ops, value)
                        .flatMap(e -> Codecs.FLOAT.parse(this.ops, e)).result())
                        .as("%s", value).contains(value);
            }
        }

        @Test
        @DisplayName("DOUBLE reads a BigDecimal with many digits as the nearest double")
        void doubleFromBigDecimal() {
            final BigDecimal many = new BigDecimal("0.1000000000000000055511151231257827021181583404541015625");
            assertThat(Codecs.DOUBLE.parse(this.ops, many).result()).contains(0.1);
        }
    }

    @Nested
    @DisplayName("range codecs")
    class Ranges {

        private final TestOps ops = TestOps.INSTANCE;

        @Test
        @DisplayName("intRange accepts both bounds and rejects one past them, when reading and when writing")
        void intRangeBounds() {
            final Codec<Integer> codec = Codecs.intRange(-3, 7);
            assertThat(codec.parse(this.ops, -3).result()).contains(-3);
            assertThat(codec.parse(this.ops, 7).result()).contains(7);
            assertThat(codec.parse(this.ops, 8).error()).contains("Value 8 outside of range [-3, 7]");
            assertThat(codec.parse(this.ops, -4).error()).contains("Value -4 outside of range [-3, 7]");
            assertThat(codec.encodeStart(this.ops, 8).error()).contains("Value 8 outside of range [-3, 7]");
            assertThat(Codecs.intRange(Integer.MIN_VALUE, Integer.MAX_VALUE).parse(this.ops, Integer.MIN_VALUE)
                    .result()).contains(Integer.MIN_VALUE);
        }

        @Test
        @DisplayName("floatRange and doubleRange reject NaN and accept both bounds")
        void floatingRanges() {
            assertThat(Codecs.doubleRange(0.0, 1.0).parse(this.ops, Double.NaN).error())
                    .contains("Value NaN outside of range [0.0, 1.0]");
            assertThat(Codecs.floatRange(0.0f, 1.0f).parse(this.ops, Float.NaN).error())
                    .contains("Value NaN outside of range [0.0, 1.0]");
            assertThat(Codecs.doubleRange(0.0, 1.0).encodeStart(this.ops, Double.NaN).isError()).isTrue();
            assertThat(Codecs.doubleRange(0.0, 1.0).parse(this.ops, 1.0).result()).contains(1.0);
            assertThat(Codecs.floatRange(-1.0f, 1.0f).parse(this.ops, -1.0f).result()).contains(-1.0f);
            assertThat(Codecs.doubleRange(0.0, 1.0).parse(this.ops, Math.nextUp(1.0)).isError()).isTrue();
        }

        @Test
        @DisplayName("nonEmptyString rejects the empty text both ways, and keeps a lone space or a BOM")
        void nonEmptyString() {
            assertThat(Codecs.nonEmptyString().parse(this.ops, "").error()).contains("String cannot be empty");
            assertThat(Codecs.nonEmptyString().encodeStart(this.ops, "").error()).contains("String cannot be empty");
            assertThat(Codecs.nonEmptyString().parse(this.ops, " ").result()).contains(" ");
            assertThat(Codecs.nonEmptyString().parse(this.ops, "\uFEFF").result()).contains("\uFEFF");
        }
    }

    @Nested
    @DisplayName("messages of compound codecs")
    class CompoundMessages {

        private final TestOps ops = TestOps.INSTANCE;

        @Test
        @DisplayName("a list reports every bad element in order, and keeps the good ones as a partial result")
        void listReportsAllErrors() {
            final DataResult<List<Integer>> result = Codecs.list(Codecs.INT).parse(this.ops, List.of(1, "a", 2, true));

            assertThat(result.error()).contains("Errors decoding list: Not a number: a, Not a number: true");
            assertThat(result.partialResult()).contains(List.of(1, 2));
        }

        @Test
        @DisplayName("a list stops writing at the first element that cannot be written")
        void listEncodeStops() {
            final DataResult<Object> result =
                    Codecs.list(Codecs.intRange(0, 1)).encodeStart(this.ops, List.of(0, 5, 9));

            assertThat(result.error()).contains("Value 5 outside of range [0, 1]");
        }

        @Test
        @DisplayName("either names the errors of both sides when neither matches")
        void eitherNamesBothErrors() {
            final DataResult<Either<Integer, Boolean>> result =
                    Codecs.either(Codecs.INT, Codecs.BOOL).parse(this.ops, "x");

            assertThat(result.error())
                    .contains("Neither left nor right codec matched: Not a number: x / Not a boolean: x");
        }

        @Test
        @DisplayName("either keeps at most MAX_NESTED_MESSAGE_LENGTH characters of the message of each side")
        void eitherShortensLongMessages() {
            final String text = "x".repeat(Codecs.MAX_NESTED_MESSAGE_LENGTH * 3);

            final String message = Codecs.either(Codecs.INT, Codecs.BOOL).parse(this.ops, text).error().orElseThrow();

            assertThat(message).startsWith("Neither left nor right codec matched: Not a number: xxx")
                    .contains(" characters left out) ... xxx")
                    .contains("xxx / Not a boolean: xxx")
                    .hasSizeLessThan(2 * Codecs.MAX_NESTED_MESSAGE_LENGTH + 200);
        }

        @Test
        @DisplayName("a shortened message keeps its end, where the innermost cause stands")
        void shortenedMessageKeepsTheEnd() {
            final String text = "x".repeat(Codecs.MAX_NESTED_MESSAGE_LENGTH * 3) + "-the-end";

            final String message = Codecs.either(Codecs.INT, Codecs.BOOL).parse(this.ops, text).error().orElseThrow();

            assertThat(message).contains("-the-end / Not a boolean: xxx").endsWith("-the-end");
        }

        @Test
        @DisplayName("a list keeps the errors of its elements up to MAX_NESTED_MESSAGE_LENGTH and counts the rest")
        void listShortensManyErrors() {
            final List<String> texts = Collections.nCopies(1000, "y".repeat(100));

            final String message = Codecs.list(Codecs.INT).parse(this.ops, texts).error().orElseThrow();

            assertThat(message).startsWith("Errors decoding list: Not a number: yyy").endsWith(" more errors")
                    .hasSizeLessThan(Codecs.MAX_NESTED_MESSAGE_LENGTH + 300);
        }

        @Test
        @DisplayName("either prefers the left side when both sides could read the data")
        void eitherPrefersLeft() {
            assertThat(Codecs.either(Codecs.INT, Codecs.LONG).parse(this.ops, 5).result())
                    .contains(Either.left(5));
        }

        @Test
        @DisplayName("withErrorContext puts the name in front of every error, reading and writing")
        void withErrorContext() {
            final Codec<Integer> codec = Codecs.intRange(0, 1).withErrorContext("level");
            assertThat(codec.parse(this.ops, "x").error()).contains("level: Not a number: x");
            assertThat(codec.encodeStart(this.ops, 3).error()).contains("level: Value 3 outside of range [0, 1]");
            assertThat(codec.parse(this.ops, 1).result()).contains(1);
        }

        @Test
        @DisplayName("orElse tries the second codec only when the first fails, and reports the error of the second")
        void orElse() {
            final Codec<Integer> codec = Codecs.intRange(0, 1).orElse(Codecs.intRange(5, 6));
            assertThat(codec.parse(this.ops, 0).result()).contains(0);
            assertThat(codec.parse(this.ops, 5).result()).contains(5);
            assertThat(codec.parse(this.ops, 3).error()).contains("Value 3 outside of range [5, 6]");
        }
    }
}
