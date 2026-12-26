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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round trips of generated codecs through Gson and Jackson trees and through JSON text.
 *
 * <p>Every codec of {@link CodecShapes} must give back the value it wrote: as a tree, as text, and after a conversion
 * from one format to the other. Reading foreign data never throws: it is a success or an error, and a success can be
 * written again.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Generated codecs: round trips")
class CodecRoundTripPropertyTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.codec.types.Gen#seeds";
    private static final int CASES = 150;
    private static final int DEPTH = 4;
    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final ObjectMapper JACKSON = new ObjectMapper();

    @NotNull
    private static <T> T encode(@NotNull final CodecShapes.Shape shape, @NotNull final DynamicOps<T> ops,
                                @NotNull final Object value) {
        final DataResult<T> encoded = shape.codec().encodeStart(ops, value);
        assertThat(encoded.error()).as("encoding %s with %s", value, shape).isEmpty();
        return encoded.result().orElseThrow();
    }

    @NotNull
    private static <T> Object decode(@NotNull final CodecShapes.Shape shape, @NotNull final DynamicOps<T> ops,
                                     @NotNull final T tree) {
        final DataResult<Object> decoded = shape.codec().parse(ops, tree);
        assertThat(decoded.error()).as("decoding %s with %s", tree, shape).isEmpty();
        return decoded.result().orElseThrow();
    }

    @NotNull
    private static JsonNode jacksonText(@NotNull final JsonNode node) throws JsonProcessingException {
        return JACKSON.readTree(JACKSON.writeValueAsString(node));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("a value written to a Gson tree reads back equal")
    void gsonTree(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, DEPTH);
            final Object value = shape.value(gen);
            assertThat(decode(shape, GsonOps.INSTANCE, encode(shape, GsonOps.INSTANCE, value)))
                    .as("%s", shape).isEqualTo(value);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("a value written to a Jackson tree reads back equal")
    void jacksonTree(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, DEPTH);
            final Object value = shape.value(gen);
            assertThat(decode(shape, JacksonJsonOps.INSTANCE, encode(shape, JacksonJsonOps.INSTANCE, value)))
                    .as("%s", shape).isEqualTo(value);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("a value written as JSON text with Gson reads back equal")
    void gsonText(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, DEPTH);
            final Object value = shape.value(gen);
            final String text = GSON.toJson(encode(shape, GsonOps.INSTANCE, value));
            assertThat(decode(shape, GsonOps.INSTANCE, JsonParser.parseString(text)))
                    .as("%s from %s", shape, text).isEqualTo(value);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("a value written as JSON text with Jackson reads back equal")
    void jacksonText(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, DEPTH);
            final Object value = shape.value(gen);
            final JsonNode reread = jacksonText(encode(shape, JacksonJsonOps.INSTANCE, value));
            assertThat(decode(shape, JacksonJsonOps.INSTANCE, reread)).as("%s from %s", shape, reread)
                    .isEqualTo(value);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("a Gson tree converted to Jackson reads back equal, and the other way round")
    void acrossFormats(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, DEPTH);
            final Object value = shape.value(gen);
            final JsonNode fromGson = JacksonJsonOps.INSTANCE.convertTo(GsonOps.INSTANCE,
                    encode(shape, GsonOps.INSTANCE, value));
            final JsonElement fromJackson = GsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE,
                    encode(shape, JacksonJsonOps.INSTANCE, value));
            assertThat(decode(shape, JacksonJsonOps.INSTANCE, fromGson)).as("%s", shape).isEqualTo(value);
            assertThat(decode(shape, GsonOps.INSTANCE, fromJackson)).as("%s", shape).isEqualTo(value);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("writing is deterministic, and writing what was read gives the same tree and text")
    void writingIsStable(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, DEPTH);
            final Object value = shape.value(gen);
            final JsonElement first = encode(shape, GsonOps.INSTANCE, value);
            final JsonElement again = encode(shape, GsonOps.INSTANCE, value);
            final JsonElement rewritten = encode(shape, GsonOps.INSTANCE, decode(shape, GsonOps.INSTANCE, first));
            assertThat(GSON.toJson(again)).isEqualTo(GSON.toJson(first));
            assertThat(GSON.toJson(rewritten)).as("%s", shape).isEqualTo(GSON.toJson(first));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("reading data written by another codec never throws, and what it reads it can write and read again")
    void foreignDataNeverThrows(final long seed) {
        Gen.forAll(seed, CASES * 2, (gen, i) -> {
            final CodecShapes.Shape reader = CodecShapes.any(gen, DEPTH);
            final CodecShapes.Shape writer = CodecShapes.any(gen, DEPTH);
            final JsonElement foreign = encode(writer, GsonOps.INSTANCE, writer.value(gen));

            final DataResult<Object> read = reader.codec().parse(GsonOps.INSTANCE, foreign);

            assertThat(read.isSuccess() || read.error().isPresent()).isTrue();
            if (read.isSuccess()) {
                final Object value = read.result().orElseThrow();
                assertThat(decode(reader, GsonOps.INSTANCE, encode(reader, GsonOps.INSTANCE, value)))
                        .as("%s read %s as %s", reader, foreign, value).isEqualTo(value);
            }
        });
    }
}
