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

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Laws of the codec combinators, checked as equivalences on generated codecs and on generated foreign data.
 *
 * <p>Mapping with the identity, mapping with functions that always succeed, adding an error context and falling
 * back to a second codec change nothing on data the codec can read and on values it can write; on data it cannot read,
 * they keep it an error.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Codec combinator laws")
class CodecCombinatorLawsTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.codec.types.Gen#seeds";
    private static final int CASES = 150;

    /**
     * Checks that two codecs write the same tree for a value, and read the same result from own and foreign data.
     */
    private static void assertEquivalent(@NotNull final String law, @NotNull final Codec<Object> expected,
                                         @NotNull final Codec<Object> actual, @NotNull final Object value,
                                         @NotNull final JsonElement foreign) {
        final DataResult<JsonElement> written = expected.encodeStart(GsonOps.INSTANCE, value);
        assertThat(actual.encodeStart(GsonOps.INSTANCE, value).result()).as("%s: writing %s", law, value)
                .isEqualTo(written.result());
        final JsonElement own = written.result().orElseThrow();
        assertThat(actual.parse(GsonOps.INSTANCE, own).result()).as("%s: reading %s", law, own)
                .isEqualTo(expected.parse(GsonOps.INSTANCE, own).result());
        final DataResult<Object> expectedForeign = expected.parse(GsonOps.INSTANCE, foreign);
        final DataResult<Object> actualForeign = actual.parse(GsonOps.INSTANCE, foreign);
        assertThat(actualForeign.isSuccess()).as("%s: reading foreign %s", law, foreign)
                .isEqualTo(expectedForeign.isSuccess());
        assertThat(actualForeign.result()).isEqualTo(expectedForeign.result());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("xmap, flatXmap, comapFlatMap and flatComapMap with identities equal the codec itself")
    void identityMappings(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, 3);
            final Codec<Object> codec = shape.codec();
            final Object value = shape.value(gen);
            final JsonElement foreign = TypeShapes.json(gen, 3);
            assertEquivalent("xmap", codec, codec.xmap(Function.identity(), Function.identity()), value, foreign);
            assertEquivalent("flatXmap", codec, codec.flatXmap(DataResult::success, DataResult::success), value,
                    foreign);
            assertEquivalent("comapFlatMap", codec, codec.comapFlatMap(DataResult::success, Function.identity()),
                    value, foreign);
            assertEquivalent("flatComapMap", codec, codec.flatComapMap(Function.identity(), DataResult::success),
                    value, foreign);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("withErrorContext, orElse with itself and Codec.of(codec, codec) equal the codec on successes")
    void decorations(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, 3);
            final Codec<Object> codec = shape.codec();
            final Object value = shape.value(gen);
            final JsonElement foreign = TypeShapes.json(gen, 3);
            assertEquivalent("withErrorContext", codec, codec.withErrorContext("ctx"), value, foreign);
            assertEquivalent("orElse", codec, codec.orElse(codec), value, foreign);
            assertEquivalent("of", codec, Codec.of(codec, codec), value, foreign);
            final DataResult<Object> error = codec.withErrorContext("ctx").parse(GsonOps.INSTANCE, foreign);
            error.error().ifPresent(message -> assertThat(message).startsWith("ctx: "));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("mapping twice equals mapping once with the composed functions")
    void composition(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, 3);
            final Codec<Object> codec = shape.codec();
            final Object value = shape.value(gen);
            final Function<Object, Object> wrap = v -> new CodecShapes.Holder(v);
            final Function<Object, Object> unwrap = h -> ((CodecShapes.Holder) h).value();
            final Codec<Object> twice = codec.xmap(wrap, unwrap).xmap(wrap, unwrap);
            final Codec<Object> once = codec.xmap(wrap.andThen(wrap), unwrap.compose(unwrap));
            final Object wrapped = new CodecShapes.Holder(new CodecShapes.Holder(value));
            assertEquivalent("composition", once, twice, wrapped, TypeShapes.json(gen, 3));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("listOf equals Codecs.list, and optionalOf equals Codecs.optional")
    @SuppressWarnings("unchecked")
    void shorthands(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, 2);
            final Codec<Object> codec = shape.codec();
            final JsonElement foreign = TypeShapes.json(gen, 3);
            assertEquivalent("listOf", (Codec<Object>) (Codec<?>) Codecs.list(codec),
                    (Codec<Object>) (Codec<?>) codec.listOf(), CodecShapes.list(shape).value(gen), foreign);
            if (shape.kind() != CodecShapes.Kind.ANY) {
                assertEquivalent("optionalOf", (Codec<Object>) (Codec<?>) Codecs.optional(codec),
                        (Codec<Object>) (Codec<?>) codec.optionalOf(), CodecShapes.optional(shape).value(gen), foreign);
            }
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("Codecs.optional reads null as empty and every other value exactly as its codec reads it")
    void optionalReadsWhatItsCodecReads(final long seed) {
        Gen.forAll(seed, CASES * 2, (gen, i) -> {
            final CodecShapes.Shape shape = CodecShapes.any(gen, 3);
            final Codec<Optional<Object>> optional = Codecs.optional(shape.codec());
            // Foreign data, or data written by another generated codec, or data written by this codec
            final CodecShapes.Shape writer = gen.nextBoolean() ? shape : CodecShapes.any(gen, 3);
            final JsonElement data = gen.chance(0.3)
                    ? TypeShapes.json(gen, 3)
                    : writer.codec().encodeStart(GsonOps.INSTANCE, writer.value(gen)).result().orElse(JsonNull.INSTANCE);

            final DataResult<Optional<Object>> read = optional.parse(GsonOps.INSTANCE, data);

            if (data.isJsonNull()) {
                assertThat(read.result()).as("%s reading null", shape).contains(Optional.empty());
            } else {
                final DataResult<Object> inner = shape.codec().parse(GsonOps.INSTANCE, data);
                assertThat(read.isSuccess()).as("%s reading %s", shape, data).isEqualTo(inner.isSuccess());
                assertThat(read.result()).as("%s reading %s", shape, data).isEqualTo(inner.result().map(Optional::of));
                assertThat(read.error()).as("%s reading %s", shape, data).isEqualTo(inner.error());
            }
        });
    }
}
