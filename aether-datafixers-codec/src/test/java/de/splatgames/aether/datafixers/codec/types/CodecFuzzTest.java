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

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Feeds generated codecs and types with random JSON, and the integer codecs with random numbers.
 *
 * <p>Reading foreign data is a success or an error, never an exception, and what was read can be written again. The
 * integer codecs accept a number exactly when it is a whole number in the range of their type.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Codecs and types with random input")
class CodecFuzzTest {

    @Nullable
    private static JsonElement parse(@NotNull final String text) {
        try {
            return JsonParser.parseString(text);
        } catch (final JsonParseException e) {
            return null;
        }
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("generated codecs read random JSON without an exception")
    void codecsReadRandomJson(@NotNull final FuzzedDataProvider data) {
        final long seed = data.consumeLong();
        final JsonElement json = parse(data.consumeRemainingAsString());
        if (json == null) {
            return;
        }
        final Gen gen = new Gen(seed);
        for (int i = 0; i < 4; i++) {
            final CodecShapes.Shape shape = CodecShapes.any(gen, 3);
            final DataResult<Object> read = shape.codec().parse(GsonOps.INSTANCE, json);
            assertThat(read.isSuccess() || read.error().isPresent()).isTrue();
            read.result().ifPresent(value -> assertThat(shape.codec().encodeStart(GsonOps.INSTANCE, value).error())
                    .as("%s read %s", shape, json).isEmpty());
        }
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("generated types read random JSON without an exception")
    @SuppressWarnings("unchecked")
    void typesReadRandomJson(@NotNull final FuzzedDataProvider data) {
        final long seed = data.consumeLong();
        final JsonElement json = parse(data.consumeRemainingAsString());
        if (json == null) {
            return;
        }
        final Gen gen = new Gen(seed);
        for (int i = 0; i < 4; i++) {
            final TypeShapes.Schema schema = TypeShapes.any(gen, 3);
            final Type<Object> type = (Type<Object>) schema.template().apply(TypeFamily.empty());
            final DataResult<Object> read = type.read(new Dynamic<>(GsonOps.INSTANCE, json));
            assertThat(read.isSuccess() || read.error().isPresent()).isTrue();
            read.result().ifPresent(value -> assertThat(type.write(value, GsonOps.INSTANCE).error())
                    .as("%s read %s", schema, json).isEmpty());
        }
    }

    @FuzzTest(maxDuration = "30s")
    @DisplayName("integer codecs accept exactly the whole numbers in their range")
    void integerCodecsMatchModel(@NotNull final FuzzedDataProvider data) {
        final String text = data.consumeRemainingAsString();
        final BigDecimal number;
        try {
            number = new BigDecimal(text.strip());
        } catch (final NumberFormatException e) {
            return;
        }
        final JsonElement parsed = parse(text);
        assertWhole(Codecs.BYTE, Byte.MIN_VALUE, Byte.MAX_VALUE, number);
        assertWhole(Codecs.SHORT, Short.MIN_VALUE, Short.MAX_VALUE, number);
        assertWhole(Codecs.INT, Integer.MIN_VALUE, Integer.MAX_VALUE, number);
        assertWhole(Codecs.LONG, Long.MIN_VALUE, Long.MAX_VALUE, number);
        if (parsed != null && parsed.isJsonPrimitive() && parsed.getAsJsonPrimitive().isNumber()) {
            // Gson keeps the text and parses it lazily
            assertAgree(Codecs.LONG, GsonOps.INSTANCE, parsed, Long.MIN_VALUE, Long.MAX_VALUE, number);
            assertAgree(Codecs.INT, GsonOps.INSTANCE, parsed, Integer.MIN_VALUE, Integer.MAX_VALUE, number);
        }
        final double asDouble = number.doubleValue();
        if (Double.isFinite(asDouble)) {
            assertAgree(Codecs.LONG, GsonOps.INSTANCE, new JsonPrimitive(asDouble), Long.MIN_VALUE, Long.MAX_VALUE,
                    new BigDecimal(asDouble));
        }
        for (final Codec<?> codec : new Codec<?>[]{Codecs.FLOAT, Codecs.DOUBLE}) {
            assertThat(codec.parse(GsonOps.INSTANCE, new JsonPrimitive(number)).isSuccess()).isTrue();
        }
    }

    private static void assertWhole(@NotNull final Codec<? extends Number> codec, final long min, final long max,
                                    @NotNull final BigDecimal number) {
        assertAgree(codec, GsonOps.INSTANCE, new JsonPrimitive(number), min, max, number);
        assertAgree(codec, JacksonJsonOps.INSTANCE, DecimalNode.valueOf(number), min, max, number);
    }

    private static <T> void assertAgree(@NotNull final Codec<? extends Number> codec,
                                        @NotNull final DynamicOps<T> ops,
                                        @NotNull final T input,
                                        final long min,
                                        final long max,
                                        @NotNull final BigDecimal number) {
        final DataResult<? extends Number> read = codec.parse(ops, input);
        final Optional<Long> expected = whole(number, min, max);
        assertThat(read.result().map(Number::longValue)).as("%s read with %s", number, codec).isEqualTo(expected);
        if (expected.isEmpty()) {
            assertThat(read.error()).isPresent();
        }
    }

    /**
     * The model: a whole number in the range, compared without expanding the number.
     */
    @NotNull
    private static Optional<Long> whole(@NotNull final BigDecimal number, final long min, final long max) {
        if (number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0) {
            return Optional.empty();
        }
        // In range, so the number is small and stripping is cheap
        final BigDecimal stripped = number.stripTrailingZeros();
        return stripped.scale() <= 0 ? Optional.of(stripped.longValueExact()) : Optional.empty();
    }
}
