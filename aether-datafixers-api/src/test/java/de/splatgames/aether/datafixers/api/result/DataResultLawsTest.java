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

package de.splatgames.aether.datafixers.api.result;

import de.splatgames.aether.datafixers.api.testsupport.Gen;
import de.splatgames.aether.datafixers.api.util.Either;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Laws of {@link DataResult} checked for generated results and functions.
 *
 * <p>A result is a success, an error without a partial result, or an error with one. Functions are drawn from small
 * families whose members are told apart by a constant, so that a failure message names a reproducible case.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DataResult laws")
class DataResultLawsTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.api.testsupport.Gen#seeds";
    private static final int CASES = 300;

    @NotNull
    static DataResult<Integer> result(@NotNull final Gen gen) {
        return switch (gen.nextInt(3)) {
            case 0 -> DataResult.success(gen.anyInt());
            case 1 -> DataResult.error(gen.string(6));
            default -> DataResult.error(gen.string(6), gen.anyInt());
        };
    }

    @NotNull
    static Function<Integer, Integer> function(@NotNull final Gen gen) {
        final int k = gen.between(-5, 5);
        return switch (gen.nextInt(4)) {
            case 0 -> new Named<>("add " + k, x -> x + k);
            case 1 -> new Named<>("mul " + k, x -> x * k);
            case 2 -> new Named<>("xor " + k, x -> x ^ k);
            default -> new Named<>("const " + k, x -> k);
        };
    }

    /**
     * Returns a function that gives a success, an error or an error with a partial result, depending on its input.
     */
    @NotNull
    static Function<Integer, DataResult<Integer>> kleisli(@NotNull final Gen gen) {
        final int k = gen.between(1, 7);
        final String tag = gen.name();
        return new Named<>("kleisli " + tag + " " + k, x -> switch (Math.floorMod(x, 3 + k % 2)) {
            case 0 -> DataResult.success(x + k);
            case 1 -> DataResult.error(tag + x);
            case 2 -> DataResult.error(tag + x, x - k);
            default -> DataResult.success(x * k);
        });
    }

    @Nested
    @DisplayName("map is a functor")
    class Functor {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("map with the identity changes nothing")
        void identity(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                assertThat(r.map(Function.identity())).isEqualTo(r);
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("mapping twice equals mapping once with the composed function")
        void composition(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final Function<Integer, Integer> f = function(gen);
                final Function<Integer, Integer> g = function(gen);
                assertThat(r.map(f).map(g)).as("%s, %s then %s", r, f, g).isEqualTo(r.map(f.andThen(g)));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("map keeps the kind of a result and the message of an error")
        void keepsKindAndMessage(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final Function<Integer, Integer> f = function(gen);
                final DataResult<Integer> mapped = r.map(f);
                assertThat(mapped.isSuccess()).isEqualTo(r.isSuccess());
                assertThat(mapped.error()).isEqualTo(r.error());
                assertThat(mapped.result()).isEqualTo(r.result().map(f));
                assertThat(mapped.partialResult()).isEqualTo(r.partialResult().map(f));
            });
        }
    }

    @Nested
    @DisplayName("flatMap is a monad")
    class Monad {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("left identity: success(a).flatMap(k) equals k(a)")
        void leftIdentity(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final int a = gen.anyInt();
                final Function<Integer, DataResult<Integer>> k = kleisli(gen);
                assertThat(DataResult.success(a).flatMap(k)).as("%s with %d", k, a).isEqualTo(k.apply(a));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("right identity: r.flatMap(success) equals r")
        void rightIdentity(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                assertThat(r.flatMap(DataResult::success)).isEqualTo(r);
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("associativity: (r >>= f) >>= g equals r >>= (x -> f(x) >>= g)")
        void associativity(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final Function<Integer, DataResult<Integer>> f = kleisli(gen);
                final Function<Integer, DataResult<Integer>> g = kleisli(gen);
                assertThat(r.flatMap(f).flatMap(g)).as("%s, %s, %s", r, f, g)
                        .isEqualTo(r.flatMap(x -> f.apply(x).flatMap(g)));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("map equals flatMap followed by success")
        void mapIsFlatMapOfSuccess(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final Function<Integer, Integer> f = function(gen);
                assertThat(r.map(f)).isEqualTo(r.flatMap(x -> DataResult.success(f.apply(x))));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an error never becomes a success through flatMap, and keeps its message at the front")
        void errorStaysError(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final Function<Integer, DataResult<Integer>> f = kleisli(gen);
                final DataResult<Integer> bound = r.flatMap(f);
                if (r.isError()) {
                    assertThat(bound.isError()).isTrue();
                    assertThat(bound.error().orElseThrow()).startsWith(r.error().orElseThrow());
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an error without a partial result never calls the function")
        void errorWithoutPartialSkipsFunction(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> error = DataResult.error(gen.string(5));
                final AtomicInteger calls = new AtomicInteger();
                error.map(x -> calls.incrementAndGet());
                error.flatMap(x -> DataResult.success(calls.incrementAndGet()));
                error.ifSuccess(x -> calls.incrementAndGet());
                assertThat(calls).hasValue(0);
            });
        }
    }

    @Nested
    @DisplayName("mapError")
    class MapError {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("is the identity on a success and keeps the partial result of an error")
        void touchesOnlyTheMessage(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final String prefix = gen.string(3);
                final DataResult<Integer> mapped = r.mapError(m -> prefix + m);
                if (r.isSuccess()) {
                    assertThat(mapped).isSameAs(r);
                } else {
                    assertThat(mapped.error()).contains(prefix + r.error().orElseThrow());
                    assertThat(mapped.partialResult()).isEqualTo(r.partialResult());
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composes: mapError(f).mapError(g) equals mapError(g after f)")
        void composes(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final String a = gen.string(3);
                final String b = gen.string(3);
                final Function<String, String> f = m -> a + m;
                final Function<String, String> g = m -> m + b;
                assertThat(r.mapError(f).mapError(g)).isEqualTo(r.mapError(f.andThen(g)));
                assertThat(r.mapError(Function.identity())).isEqualTo(r);
            });
        }
    }

    @Nested
    @DisplayName("apply2")
    class Apply2 {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("matches a model: success only for two successes, messages joined with '; ' from left to right")
        void matchesModel(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> a = result(gen);
                final DataResult<Integer> b = result(gen);
                final BiFunction<Integer, Integer, Integer> f = (x, y) -> 31 * x + y;

                final DataResult<Integer> combined = a.apply2(b, f);

                final List<String> messages = new ArrayList<>();
                a.error().ifPresent(messages::add);
                b.error().ifPresent(messages::add);
                final Optional<Integer> left = a.result().or(a::partialResult);
                final Optional<Integer> right = b.result().or(b::partialResult);
                final Optional<Integer> value = left.isPresent() && right.isPresent()
                        ? Optional.of(f.apply(left.get(), right.get()))
                        : Optional.empty();
                if (messages.isEmpty()) {
                    assertThat(combined).as("%s, %s", a, b).isEqualTo(DataResult.success(value.orElseThrow()));
                } else {
                    assertThat(combined.error()).as("%s, %s", a, b).contains(String.join("; ", messages));
                    assertThat(combined.partialResult()).as("%s, %s", a, b).isEqualTo(value);
                    assertThat(combined.result()).isEmpty();
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("is associative in its value and its messages")
        void associative(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> a = result(gen);
                final DataResult<Integer> b = result(gen);
                final DataResult<Integer> c = result(gen);
                final DataResult<Integer> leftFirst = a.apply2(b, Integer::sum).apply2(c, Integer::sum);
                final DataResult<Integer> rightFirst = a.apply2(b.apply2(c, Integer::sum), Integer::sum);
                assertThat(leftFirst).as("%s, %s, %s", a, b, c).isEqualTo(rightFirst);
            });
        }
    }

    @Nested
    @DisplayName("accessors agree with each other")
    class Accessors {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("isSuccess, isError, result, error, partialResult and toEither describe the same state")
        void consistent(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final Either<String, Integer> either = r.toEither();
                assertThat(r.isError()).isNotEqualTo(r.isSuccess());
                assertThat(r.result().isPresent()).isEqualTo(r.isSuccess());
                assertThat(r.error().isPresent()).isEqualTo(r.isError());
                if (r.isSuccess()) {
                    assertThat(r.partialResult()).isEmpty();
                    assertThat(either.right()).isEqualTo(r.result());
                    assertThat(either.left()).isEmpty();
                } else {
                    assertThat(either.left()).isEqualTo(r.error());
                    assertThat(either.right()).isEmpty();
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("orElse, orElseGet, getOrThrow and resultOrPartial pick the value the state promises")
        void extraction(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final int fallback = gen.anyInt();
                final List<String> reported = new ArrayList<>();
                if (r.isSuccess()) {
                    final int value = r.result().orElseThrow();
                    assertThat(r.orElse(fallback)).isEqualTo(value);
                    assertThat(r.orElseGet(() -> fallback)).isEqualTo(value);
                    assertThat(r.getOrThrow(IllegalStateException::new)).isEqualTo(value);
                    assertThat(r.resultOrPartial(reported::add)).isEqualTo(value);
                    assertThat(reported).isEmpty();
                } else {
                    final String message = r.error().orElseThrow();
                    assertThat(r.orElse(fallback)).isEqualTo(fallback);
                    assertThat(r.orElseGet(() -> fallback)).isEqualTo(fallback);
                    assertThatThrownBy(() -> r.getOrThrow(IllegalStateException::new))
                            .isInstanceOf(IllegalStateException.class).hasMessage(message);
                    if (r.partialResult().isPresent()) {
                        assertThat(r.resultOrPartial(reported::add)).isEqualTo(r.partialResult().get());
                    } else {
                        assertThatThrownBy(() -> r.resultOrPartial(reported::add))
                                .isInstanceOf(IllegalStateException.class);
                    }
                    assertThat(reported).containsExactly(message);
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("promotePartial gives a success exactly when there is a value or a partial result")
        void promotePartial(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final List<String> reported = new ArrayList<>();
                final DataResult<Integer> promoted = r.promotePartial(reported::add);
                final Optional<Integer> value = r.result().or(r::partialResult);
                if (value.isPresent()) {
                    assertThat(promoted).isEqualTo(DataResult.success(value.get()));
                } else {
                    assertThat(promoted).isSameAs(r);
                }
                assertThat(reported).hasSize(r.isError() && r.partialResult().isPresent() ? 1 : 0);
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("ifSuccess and ifError call exactly one consumer, once, and return the same result")
        void sideEffects(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final List<Object> seen = new ArrayList<>();
                assertThat(r.ifSuccess(seen::add)).isSameAs(r);
                assertThat(r.ifError(seen::add)).isSameAs(r);
                assertThat(seen).containsExactly(r.isSuccess() ? r.result().orElseThrow() : r.error().orElseThrow());
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("equal results have equal hash codes, and a rebuilt result is equal to the original")
        void equalsAndHashCode(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final DataResult<Integer> r = result(gen);
                final DataResult<Integer> copy = r.isSuccess()
                        ? DataResult.success(r.result().orElseThrow())
                        : r.partialResult().map(p -> DataResult.error(r.error().orElseThrow(), p))
                                .orElseGet(() -> DataResult.error(r.error().orElseThrow()));
                final DataResult<Integer> other = result(gen);
                assertThat(copy).isEqualTo(r).hasSameHashCodeAs(r);
                if (r.equals(other)) {
                    assertThat(other.hashCode()).isEqualTo(r.hashCode());
                }
                assertThat(r).isNotEqualTo(null);
            });
        }
    }

    /**
     * A function with a name, so that a failure message says which function was drawn.
     */
    private record Named<A, B>(@NotNull String name, @NotNull Function<A, B> function) implements Function<A, B> {

        /**
         * {@inheritDoc}
         *
         * @param a {@inheritDoc}
         * @return {@inheritDoc}
         */
        @Override
        @NotNull
        public B apply(@NotNull final A a) {
            return this.function.apply(a);
        }

        /**
         * Returns the name of the function.
         *
         * @return the name, never {@code null}
         */
        @Override
        @NotNull
        public String toString() {
            return this.name;
        }
    }
}
