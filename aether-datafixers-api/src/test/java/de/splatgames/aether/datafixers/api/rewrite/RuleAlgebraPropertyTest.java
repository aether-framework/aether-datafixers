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


package de.splatgames.aether.datafixers.api.rewrite;

import de.splatgames.aether.datafixers.api.fix.Fixes;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.testsupport.ObjectTrees;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The combinators of {@link Rules}, {@link TypeRewriteRule} and {@link Fixes} against a model: random trees of
 * combinators over a few leaf rules are evaluated both ways on random integers. The traversals {@code everywhere},
 * {@code topDown}, {@code bottomUp}, {@code all} and {@code one} are compared with a model on random nested lists.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Rule combinators against a model")
class RuleAlgebraPropertyTest {

    private static final int CASES = 400;

    @NotNull
    static LongStream seeds() {
        return LongStream.of(ObjectTrees.SEEDS);
    }

    /**
     * A rule together with its model, a function from an integer to the result or empty for no match.
     */
    private record Pair(@NotNull TypeRewriteRule rule, @NotNull Function<Integer, Optional<Integer>> model,
                        @NotNull String text) {
    }

    @NotNull
    private static Pair leaf(@NotNull final SplittableRandom random) {
        return switch (random.nextInt(6)) {
            case 0 -> new Pair(TypeRewriteRule.identity(), Optional::of, "identity");
            case 1 -> new Pair(TypeRewriteRule.fail(), x -> Optional.empty(), "fail");
            case 2 -> {
                final int k = random.nextInt(1, 5);
                yield new Pair(Rules.transformType("add" + k, Type.INT, x -> x + k), x -> Optional.of(x + k),
                        "add" + k);
            }
            case 3 -> new Pair(Rules.transformType("upper", Type.STRING, String::toUpperCase),
                    x -> Optional.empty(), "otherType");
            case 4 -> new Pair(Rules.noop(), Optional::of, "noop");
            default -> new Pair(halfOfEven(), x -> x % 2 == 0 ? Optional.of(x / 2) : Optional.empty(), "halfOfEven");
        };
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private static TypeRewriteRule halfOfEven() {
        return (type, input) -> {
            final int value = ((Typed<Integer>) input).value();
            return value % 2 == 0 ? Optional.of(((Typed<Integer>) input).withValue(value / 2)) : Optional.empty();
        };
    }

    @NotNull
    private static Pair tree(@NotNull final SplittableRandom random, final int depth) {
        if (depth == 0 || random.nextInt(3) == 0) {
            return leaf(random);
        }
        final int kind = random.nextInt(14);
        if (kind < 4) {
            final int size = random.nextInt(4);
            final List<Pair> parts = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                parts.add(tree(random, depth - 1));
            }
            final TypeRewriteRule[] rules = parts.stream().map(Pair::rule).toArray(TypeRewriteRule[]::new);
            final String names = parts.stream().map(Pair::text).toList().toString();
            return switch (kind) {
                case 0 -> new Pair(Rules.seq(rules), x -> {
                    Optional<Integer> current = Optional.of(x);
                    for (final Pair part : parts) {
                        current = current.flatMap(part.model());
                    }
                    return current;
                }, "seq" + names);
                case 1 -> new Pair(kind == 1 && random.nextBoolean() ? Rules.seqAll(rules)
                        : Fixes.composite("composite", rules), x -> {
                            int current = x;
                            for (final Pair part : parts) {
                                current = part.model().apply(current).orElse(current);
                            }
                            return Optional.of(current);
                        }, "seqAll" + names);
                default -> new Pair(Rules.choice(rules), x -> {
                    for (final Pair part : parts) {
                        final Optional<Integer> result = part.model().apply(x);
                        if (result.isPresent()) {
                            return result;
                        }
                    }
                    return Optional.empty();
                }, "choice" + names);
            };
        }
        final Pair a = tree(random, depth - 1);
        return switch (kind) {
            case 4 -> new Pair(Rules.checkOnce(a.rule()), a.model(), "checkOnce(" + a.text() + ")");
            case 5 -> new Pair(Rules.tryOnce(a.rule()), x -> Optional.of(a.model().apply(x).orElse(x)),
                    "tryOnce(" + a.text() + ")");
            case 6 -> new Pair(a.rule().orKeep(), x -> Optional.of(a.model().apply(x).orElse(x)),
                    "orKeep(" + a.text() + ")");
            case 7 -> {
                final Pair b = tree(random, depth - 1);
                yield new Pair(a.rule().andThen(b.rule()), x -> a.model().apply(x).flatMap(b.model()),
                        "andThen(" + a.text() + ", " + b.text() + ")");
            }
            case 8 -> {
                final Pair b = tree(random, depth - 1);
                yield new Pair(a.rule().orElse(b.rule()), x -> a.model().apply(x).or(() -> b.model().apply(x)),
                        "orElse(" + a.text() + ", " + b.text() + ")");
            }
            case 9 -> new Pair(a.rule().named("n"), a.model(), "named(" + a.text() + ")");
            case 10 -> new Pair(Rules.log("m", a.rule(), message -> { }), a.model(), "log(" + a.text() + ")");
            case 11 -> new Pair(Fixes.conditional("positive", t -> (Integer) t.value() > 0, a.rule()),
                    x -> x > 0 ? a.model().apply(x) : Optional.empty(), "conditional(" + a.text() + ")");
            case 12 -> new Pair(Rules.ifType(Type.INT, a.rule()), a.model(), "ifType(int, " + a.text() + ")");
            default -> new Pair(a.rule().ifType(Type.STRING), x -> Optional.empty(), "ifType(string)");
        };
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("every combination of seq, seqAll, choice, andThen, orElse, orKeep and the others matches its model")
    void combinatorsMatchTheModel(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Pair pair = tree(random, 4);
            final int value = random.nextInt(-20, 41);
            final Typed<Integer> input = new Typed<>(Type.INT, value);

            final Optional<Object> actual = pair.rule().rewrite(Type.INT, input).<Object>map(Typed::value);

            assertThat(actual).as("seed %d case %d %s on %d", seed, i, pair.text(), value)
                    .isEqualTo(pair.model().apply(value).map(Object.class::cast));
            assertThat(pair.rule().apply(input).value()).as("apply keeps the input on no match")
                    .isEqualTo(pair.model().apply(value).orElse(value));
            assertThat(pair.rule().toString()).isNotNull();
        }
    }

    // ------------------------------------------------------------------ traversals

    @NotNull
    private static Type<?> listType(final int depth) {
        return depth == 0 ? Type.INT : Type.list(listType(depth - 1));
    }

    @NotNull
    private static Object nested(@NotNull final SplittableRandom random, final int depth) {
        if (depth == 0) {
            return random.nextInt(-5, 20);
        }
        final List<Object> list = new ArrayList<>();
        final int size = random.nextInt(4);
        for (int i = 0; i < size; i++) {
            list.add(nested(random, depth - 1));
        }
        return list;
    }

    @NotNull
    private static Object increment(@NotNull final Object value) {
        if (value instanceof Integer number) {
            return number + 1;
        }
        return ((List<?>) value).stream().map(RuleAlgebraPropertyTest::increment).toList();
    }

    /**
     * The model of {@code appendSum} on the innermost lists, applied before (top down) or after (bottom up) the
     * increment of their entries.
     */
    @NotNull
    private static Object sumAndIncrement(@NotNull final Object value, final int depth, final boolean topDown) {
        if (depth == 0) {
            return (Integer) value + 1;
        }
        final List<?> list = (List<?>) value;
        if (depth == 1) {
            final List<Object> result = new ArrayList<>(list);
            if (topDown) {
                result.add(sum(list));
                return result.stream().map(x -> (Object) ((Integer) x + 1)).toList();
            }
            final List<Object> incremented = new ArrayList<>(result.stream().map(x -> (Object) ((Integer) x + 1))
                    .toList());
            incremented.add(sum(incremented));
            return incremented;
        }
        return list.stream().map(x -> sumAndIncrement(x, depth - 1, topDown)).toList();
    }

    private static int sum(@NotNull final List<?> list) {
        return list.stream().mapToInt(x -> (Integer) x).sum();
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private static Typed<?> typed(@NotNull final Type<?> type, @NotNull final Object value) {
        return new Typed<>((Type<Object>) type, value);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("everywhere, topDown and bottomUp change every integer of nested lists exactly once")
    void deepTraversalsReachEveryValueOnce(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final TypeRewriteRule inc = Rules.transformType("inc", Type.INT, x -> x + 1);
        for (int i = 0; i < CASES / 4; i++) {
            final int depth = random.nextInt(4);
            final Type<?> type = listType(depth);
            final Object value = nested(random, depth);
            final String label = "seed " + seed + " case " + i + " " + value;
            for (final TypeRewriteRule traversal : List.of(Rules.everywhere(TestOps.INSTANCE, inc),
                    Rules.topDown(TestOps.INSTANCE, inc), Rules.bottomUp(TestOps.INSTANCE, inc))) {
                assertThat(traversal.rewrite(type, typed(type, value)).<Object>map(Typed::value))
                        .as(traversal + " " + label).contains(increment(value));
            }
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("topDown and everywhere apply the rule before the children, bottomUp after them")
    void traversalOrder(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final Type<List<Integer>> inner = Type.list(Type.INT);
        final TypeRewriteRule appendSum = Rules.transformType("appendSum", inner, list -> {
            final List<Integer> result = new ArrayList<>(list);
            result.add(list.stream().mapToInt(Integer::intValue).sum());
            return result;
        });
        final TypeRewriteRule rule = Rules.choice(appendSum, Rules.transformType("inc", Type.INT, x -> x + 1));
        for (int i = 0; i < CASES / 4; i++) {
            final int depth = 1 + random.nextInt(3);
            final Type<?> type = listType(depth);
            final Object value = nested(random, depth);
            final String label = "seed " + seed + " case " + i + " " + value;
            assertThat(Rules.topDown(TestOps.INSTANCE, rule).rewrite(type, typed(type, value)).<Object>map(Typed::value))
                    .as("topDown " + label).contains(sumAndIncrement(value, depth, true));
            assertThat(Rules.everywhere(TestOps.INSTANCE, rule).rewrite(type, typed(type, value)).<Object>map(Typed::value))
                    .as("everywhere " + label).contains(sumAndIncrement(value, depth, true));
            assertThat(Rules.bottomUp(TestOps.INSTANCE, rule).rewrite(type, typed(type, value)).<Object>map(Typed::value))
                    .as("bottomUp " + label).contains(sumAndIncrement(value, depth, false));
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("all needs every child to match, one changes only the first child that matches")
    void allAndOne(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final TypeRewriteRule half = halfOfEven();
        for (int i = 0; i < CASES; i++) {
            final List<Integer> list = new ArrayList<>();
            final int size = random.nextInt(5);
            for (int j = 0; j < size; j++) {
                list.add(random.nextInt(-4, 9));
            }
            final Type<List<Integer>> type = Type.list(Type.INT);
            final String label = "seed " + seed + " case " + i + " " + list;

            final Optional<Object> all = Rules.all(TestOps.INSTANCE, half).rewrite(type, new Typed<>(type, list))
                    .<Object>map(Typed::value);
            final Optional<Object> one = Rules.one(TestOps.INSTANCE, half).rewrite(type, new Typed<>(type, list))
                    .<Object>map(Typed::value);

            final boolean allEven = list.stream().allMatch(x -> x % 2 == 0);
            assertThat(all).as("all " + label)
                    .isEqualTo(allEven ? Optional.of(list.stream().map(x -> x / 2).toList()) : Optional.empty());
            final int first = list.stream().filter(x -> x % 2 == 0).findFirst().map(list::indexOf).orElse(-1);
            final List<Integer> expected = new ArrayList<>(list);
            if (first >= 0) {
                expected.set(first, list.get(first) / 2);
            }
            assertThat(one).as("one " + label).isEqualTo(first < 0 ? Optional.empty() : Optional.of(expected));
        }
    }
}
