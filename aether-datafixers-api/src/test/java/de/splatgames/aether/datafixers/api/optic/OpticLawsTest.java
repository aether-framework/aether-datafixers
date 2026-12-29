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

package de.splatgames.aether.datafixers.api.optic;

import de.splatgames.aether.datafixers.api.testsupport.Gen;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Laws of the optics, checked for generated sources, foci and compositions.
 *
 * <p>The lens laws (get-set, set-get, set-set), the prism laws (a built value matches, a matched value rebuilds its
 * source), the iso laws (both directions are inverse), and the laws of affines, traversals and getters must hold for
 * every optic the factories and every composition build, not only for the hand-picked examples of the unit tests.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Optic laws")
class OpticLawsTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.api.testsupport.Gen#seeds";
    private static final int CASES = 300;

    private static final Lens<Box, Box, Point, Point> MIN =
            Lens.of("min", Box::min, (b, p) -> new Box(p, b.max(), b.label()));
    private static final Lens<Box, Box, Point, Point> MAX =
            Lens.of("max", Box::max, (b, p) -> new Box(b.min(), p, b.label()));
    private static final Lens<Box, Box, String, String> LABEL =
            Lens.of("label", Box::label, (b, l) -> new Box(b.min(), b.max(), l));
    private static final Lens<Point, Point, Integer, Integer> X =
            Lens.of("x", Point::x, (p, x) -> new Point(x, p.y()));
    private static final Lens<Point, Point, Integer, Integer> Y =
            Lens.of("y", Point::y, (p, y) -> new Point(p.x(), y));

    private static final Prism<Shape, Shape, Integer, Integer> CIRCLE = Prism.of("circle",
            s -> s instanceof Circle c ? Optional.of(c.radius()) : Optional.empty(), Circle::new);
    private static final Prism<Shape, Shape, Point, Point> RECT = Prism.of("rect",
            s -> s instanceof Rect r ? Optional.of(new Point(r.width(), r.height())) : Optional.empty(),
            p -> new Rect(p.x(), p.y()));
    /**
     * Matches the canonical decimal text of an int; every int has exactly one such text.
     */
    private static final Prism<String, String, Integer, Integer> DECIMAL = Prism.of("decimal", s -> {
        if (!s.matches("0|-?[1-9][0-9]{0,9}")) {
            return Optional.empty();
        }
        final long value = Long.parseLong(s);
        return value == (int) value ? Optional.of((int) value) : Optional.empty();
    }, String::valueOf);

    private static final Affine<List<Integer>, List<Integer>, Integer, Integer> HEAD = Affine.of("head",
            l -> l.isEmpty() ? Optional.empty() : Optional.of(l.get(0)),
            (l, v) -> {
                if (l.isEmpty()) {
                    return l;
                }
                final List<Integer> copy = new ArrayList<>(l);
                copy.set(0, v);
                return List.copyOf(copy);
            });

    private static final Traversal<Box, Box, Point, Point> CORNERS = Traversal.of("corners",
            b -> Stream.of(b.min(), b.max()),
            (b, f) -> new Box(f.apply(b.min()), f.apply(b.max()), b.label()));
    private static final Traversal<List<Integer>, List<Integer>, Integer, Integer> EACH = Traversal.of("each",
            List::stream, (l, f) -> l.stream().map(f).toList());

    @NotNull
    private static Point point(@NotNull final Gen gen) {
        return new Point(gen.anyInt(), gen.anyInt());
    }

    @NotNull
    private static Box box(@NotNull final Gen gen) {
        return new Box(point(gen), point(gen), gen.string(4));
    }

    @NotNull
    private static Shape shape(@NotNull final Gen gen) {
        return gen.nextBoolean() ? new Circle(gen.anyInt()) : new Rect(gen.anyInt(), gen.anyInt());
    }

    @NotNull
    private static String text(@NotNull final Gen gen) {
        return switch (gen.nextInt(4)) {
            case 0 -> String.valueOf(gen.anyInt());
            case 1 -> gen.oneOf("-0", "007", "+1", "", "-", "2147483648", "-2147483649", "1e3", " 1", "99999999999");
            default -> gen.string(3);
        };
    }

    @NotNull
    private static List<Integer> ints(@NotNull final Gen gen) {
        return List.copyOf(gen.listOf(6, gen::anyInt));
    }

    @NotNull
    private static Function<Integer, Integer> intFunction(@NotNull final Gen gen) {
        final int k = gen.anyInt();
        return switch (gen.nextInt(3)) {
            case 0 -> x -> x + k;
            case 1 -> x -> x ^ k;
            default -> x -> -x;
        };
    }

    /**
     * Returns a random iso on ints built from bijections: adding, xor with a constant and negation, maybe
     * reversed and composed.
     */
    @NotNull
    private static Iso<Integer, Integer, Integer, Integer> intIso(@NotNull final Gen gen, final int depth) {
        final int k = gen.anyInt();
        final Iso<Integer, Integer, Integer, Integer> base = switch (gen.nextInt(3)) {
            case 0 -> Iso.of("add" + k, x -> x + k, x -> x - k);
            case 1 -> Iso.of("xor" + k, x -> x ^ k, x -> x ^ k);
            default -> Iso.of("neg", x -> -x, x -> -x);
        };
        final Iso<Integer, Integer, Integer, Integer> maybeReversed = gen.nextBoolean() ? base : base.reverse();
        if (depth <= 0 || gen.chance(0.4)) {
            return maybeReversed;
        }
        return maybeReversed.compose(intIso(gen, depth - 1));
    }

    /**
     * Checks the three lens laws and the modify laws for one source and two foci.
     */
    private static <S, A> void assertLensLaws(@NotNull final Lens<S, S, A, A> lens,
                                              @NotNull final S source,
                                              @NotNull final A a,
                                              @NotNull final A b,
                                              @NotNull final Function<A, A> f,
                                              @NotNull final Function<A, A> g) {
        assertThat(lens.set(source, lens.get(source))).as("get-set of %s on %s", lens.id(), source)
                .isEqualTo(source);
        assertThat(lens.get(lens.set(source, a))).as("set-get of %s on %s", lens.id(), source).isEqualTo(a);
        assertThat(lens.set(lens.set(source, a), b)).as("set-set of %s on %s", lens.id(), source)
                .isEqualTo(lens.set(source, b));
        assertThat(lens.modify(source, Function.identity())).isEqualTo(source);
        assertThat(lens.modify(lens.modify(source, f), g)).isEqualTo(lens.modify(source, f.andThen(g)));
        assertThat(lens.modify(source, f)).isEqualTo(lens.set(source, f.apply(lens.get(source))));
    }

    /**
     * Checks the prism laws for one source and one focus.
     */
    private static <S, A> void assertPrismLaws(@NotNull final Prism<S, S, A, A> prism,
                                               @NotNull final S source,
                                               @NotNull final A focus,
                                               @NotNull final Function<A, A> f) {
        assertThat(prism.getOption(prism.reverseGet(focus))).as("reverseGet then getOption of %s", prism.id())
                .contains(focus);
        prism.getOption(source).ifPresentOrElse(
                a -> {
                    assertThat(prism.reverseGet(a)).as("a match of %s rebuilds %s", prism.id(), source)
                            .isEqualTo(source);
                    assertThat(prism.set(source, focus)).isEqualTo(prism.reverseGet(focus));
                    assertThat(prism.modify(source, f)).isEqualTo(prism.reverseGet(f.apply(a)));
                },
                () -> {
                    assertThat(prism.set(source, focus)).as("set of %s on a non-match", prism.id())
                            .isSameAs(source);
                    assertThat(prism.modify(source, f)).isSameAs(source);
                });
        assertThat(prism.modify(source, Function.identity())).isEqualTo(source);
    }

    /**
     * Checks that both directions of an iso are inverse and that it is a lawful lens and prism.
     */
    private static <S, A> void assertIsoLaws(@NotNull final Iso<S, S, A, A> iso,
                                             @NotNull final S source,
                                             @NotNull final A target,
                                             @NotNull final A other,
                                             @NotNull final Function<A, A> f) {
        assertThat(iso.from(iso.to(source))).as("from after to of %s", iso.id()).isEqualTo(source);
        assertThat(iso.to(iso.from(target))).as("to after from of %s", iso.id()).isEqualTo(target);
        assertThat(iso.reverse().to(target)).isEqualTo(iso.from(target));
        assertThat(iso.reverse().from(source)).isEqualTo(iso.to(source));
        assertThat(iso.reverse().reverse().to(source)).isEqualTo(iso.to(source));
        assertThat(iso.modify(source, f)).isEqualTo(iso.from(f.apply(iso.to(source))));
        assertLensLaws(iso, source, target, other, f, f);
        assertPrismLaws(iso, source, target, f);
    }

    @Nested
    @DisplayName("Lens")
    class LensLaws {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("field lenses obey get-set, set-get and set-set")
        void fieldLenses(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Box box = box(gen);
                assertLensLaws(MIN, box, point(gen), point(gen), p -> new Point(p.y(), p.x()), Function.identity());
                assertLensLaws(LABEL, box, gen.string(3), gen.string(3), s -> s + "!", String::trim);
                assertLensLaws(X, box.max(), gen.anyInt(), gen.anyInt(), intFunction(gen), intFunction(gen));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("a composed lens obeys the laws and equals the nested hand-written access")
        void composedLenses(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Box box = box(gen);
                final int a = gen.anyInt();
                final Lens<Box, Box, Integer, Integer> minX = MIN.compose(X);
                final Lens<Box, Box, Integer, Integer> maxY = MAX.compose(Y);
                assertLensLaws(minX, box, a, gen.anyInt(), intFunction(gen), intFunction(gen));
                assertLensLaws(maxY, box, a, gen.anyInt(), intFunction(gen), intFunction(gen));
                assertThat(minX.get(box)).isEqualTo(box.min().x());
                assertThat(minX.set(box, a)).isEqualTo(new Box(new Point(a, box.min().y()), box.max(), box.label()));
                assertThat(maxY.set(box, a)).isEqualTo(new Box(box.min(), new Point(box.max().x(), a), box.label()));
                assertThat(minX.id()).isEqualTo("min.x");
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composition is associative in id, get and set")
        void compositionIsAssociative(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Iso<Integer, Integer, Integer, Integer> iso = intIso(gen, 2);
                final Lens<Box, Box, Integer, Integer> left = MIN.compose(X).compose((Lens<Integer, Integer,
                        Integer, Integer>) iso);
                final Lens<Box, Box, Integer, Integer> right = MIN.compose(X.compose((Lens<Integer, Integer,
                        Integer, Integer>) iso));
                final Box box = box(gen);
                final int a = gen.anyInt();
                assertThat(left.id()).isEqualTo(right.id());
                assertThat(left.get(box)).isEqualTo(right.get(box));
                assertThat(left.set(box, a)).isEqualTo(right.set(box, a));
                assertLensLaws(left, box, a, gen.anyInt(), intFunction(gen), intFunction(gen));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composing through the Optic type gives a lawful lens, also with an iso on either side")
        @SuppressWarnings("unchecked")
        void compositionThroughOptic(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Iso<Integer, Integer, Integer, Integer> iso = intIso(gen, 2);
                final Optic<Integer, Integer, Integer, Integer> isoAsOptic = iso;
                final Optic<Point, Point, Integer, Integer> xAsOptic = X;
                final Lens<Box, Box, Integer, Integer> lensThenIso =
                        (Lens<Box, Box, Integer, Integer>) MIN.compose(xAsOptic).compose(isoAsOptic);
                final Lens<Point, Point, Integer, Integer> lensIso =
                        (Lens<Point, Point, Integer, Integer>) X.compose(isoAsOptic);
                final Box box = box(gen);
                assertLensLaws(lensThenIso, box, gen.anyInt(), gen.anyInt(), intFunction(gen), intFunction(gen));
                assertLensLaws(lensIso, box.min(), gen.anyInt(), gen.anyInt(), intFunction(gen), intFunction(gen));
                assertThat(lensThenIso.get(box)).isEqualTo(iso.to(box.min().x()));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an iso composed with a lens through the Optic type is a lawful lens")
        @SuppressWarnings("unchecked")
        void isoThenLens(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Iso<Point, Point, Point, Point> swap = Iso.of("swap",
                        p -> new Point(p.y(), p.x()), p -> new Point(p.y(), p.x()));
                final Optic<Point, Point, Integer, Integer> xAsOptic = X;
                final Lens<Point, Point, Integer, Integer> swappedX =
                        (Lens<Point, Point, Integer, Integer>) swap.compose(xAsOptic);
                final Point p = point(gen);
                assertLensLaws(swappedX, p, gen.anyInt(), gen.anyInt(), intFunction(gen), intFunction(gen));
                assertThat(swappedX.get(p)).isEqualTo(p.y());
            });
        }
    }

    @Nested
    @DisplayName("Prism")
    class PrismLaws {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("case prisms of a sum type obey the prism laws")
        void casePrisms(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Shape shape = shape(gen);
                assertPrismLaws(CIRCLE, shape, gen.anyInt(), intFunction(gen));
                assertPrismLaws(RECT, shape, point(gen), p -> new Point(p.x() + 1, p.y()));
                assertThat(CIRCLE.getOption(shape).isPresent()).isNotEqualTo(RECT.getOption(shape).isPresent());
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("a parsing prism obeys the laws on texts that match and texts that do not")
        void parsingPrism(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> assertPrismLaws(DECIMAL, text(gen), gen.anyInt(), intFunction(gen)));
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composed prisms obey the laws, directly and through the Optic type")
        @SuppressWarnings("unchecked")
        void composedPrisms(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Prism<Integer, Integer, String, String> show = Prism.of("show",
                        n -> Optional.of(String.valueOf(n)), s -> DECIMAL.getOption(s).orElseThrow());
                final Prism<Shape, Shape, String, String> circleText = CIRCLE.compose(show);
                final Prism<Shape, Shape, Integer, Integer> circleIso = (Prism<Shape, Shape, Integer, Integer>)
                        CIRCLE.compose((Optic<Integer, Integer, Integer, Integer>) intIso(gen, 2));
                final Shape shape = shape(gen);
                final int n = gen.anyInt();
                assertPrismLaws(circleText, shape, String.valueOf(n), s -> s);
                assertPrismLaws(circleIso, shape, n, intFunction(gen));
                assertThat(circleText.getOption(shape))
                        .isEqualTo(CIRCLE.getOption(shape).map(String::valueOf));
                assertThat(circleText.id()).isEqualTo("circle.show");
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an iso composed with a prism through the Optic type is a lawful prism")
        @SuppressWarnings("unchecked")
        void isoThenPrism(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Iso<String, String, String, String> trim = Iso.of("rev",
                        s -> new StringBuilder(s).reverse().toString(), s -> new StringBuilder(s).reverse().toString());
                final Prism<String, String, Integer, Integer> reversedDecimal =
                        (Prism<String, String, Integer, Integer>) trim.compose(
                                (Optic<String, String, Integer, Integer>) DECIMAL);
                final String source = gen.nextBoolean()
                        ? new StringBuilder(String.valueOf(gen.anyInt())).reverse().toString()
                        : text(gen);
                assertPrismLaws(reversedDecimal, source, gen.anyInt(), intFunction(gen));
            });
        }
    }

    @Nested
    @DisplayName("Iso")
    class IsoLaws {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("generated isos, their reverses and compositions are inverse in both directions")
        void generatedIsos(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Iso<Integer, Integer, Integer, Integer> iso = intIso(gen, 4);
                assertIsoLaws(iso, gen.anyInt(), gen.anyInt(), gen.anyInt(), intFunction(gen));
                assertIsoLaws(iso.reverse(), gen.anyInt(), gen.anyInt(), gen.anyInt(), intFunction(gen));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an iso composed with its reverse is the identity, in both orders")
        void composeWithReverse(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Iso<Integer, Integer, Integer, Integer> iso = intIso(gen, 3);
                final int n = gen.anyInt();
                assertThat(iso.compose(iso.reverse()).to(n)).isEqualTo(n);
                assertThat(iso.reverse().compose(iso).to(n)).isEqualTo(n);
                assertThat(iso.compose(Iso.identity()).to(n)).isEqualTo(iso.to(n));
                assertThat(Iso.<Integer>identity().compose(iso).from(n)).isEqualTo(iso.from(n));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composition through the Optic type and nested several times stays an iso")
        @SuppressWarnings("unchecked")
        void compositionThroughOptic(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                Optic<Integer, Integer, Integer, Integer> composed = intIso(gen, 1);
                final int steps = gen.between(1, 6);
                for (int step = 0; step < steps; step++) {
                    composed = composed.compose(intIso(gen, 1));
                }
                assertThat(composed).isInstanceOf(Iso.class);
                assertIsoLaws((Iso<Integer, Integer, Integer, Integer>) composed, gen.anyInt(), gen.anyInt(),
                        gen.anyInt(), intFunction(gen));
            });
        }
    }

    @Nested
    @DisplayName("Affine")
    class AffineLaws {

        private static <S, A> void assertAffineLaws(@NotNull final Affine<S, S, A, A> affine,
                                                    @NotNull final S source,
                                                    @NotNull final A a,
                                                    @NotNull final A b,
                                                    @NotNull final Function<A, A> f) {
            final Optional<A> focus = affine.getOption(source);
            assertThat(affine.getOption(affine.set(source, a))).as("set-get of %s on %s", affine.id(), source)
                    .isEqualTo(focus.map(x -> a));
            focus.ifPresent(x -> assertThat(affine.set(source, x)).as("get-set").isEqualTo(source));
            assertThat(affine.set(affine.set(source, a), b)).as("set-set").isEqualTo(affine.set(source, b));
            assertThat(affine.modify(source, Function.identity())).isEqualTo(source);
            assertThat(affine.modify(source, f))
                    .isEqualTo(focus.map(x -> affine.set(source, f.apply(x))).orElse(source));
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an affine of an optional element obeys the laws on empty and filled lists")
        void headOfList(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> assertAffineLaws(HEAD, ints(gen), gen.anyInt(), gen.anyInt(),
                    intFunction(gen)));
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("an affine from a lens obeys the laws and always matches")
        void fromLens(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Affine<Box, Box, Integer, Integer> affine = Affine.fromLens(MIN.compose(X));
                final Box box = box(gen);
                assertAffineLaws(affine, box, gen.anyInt(), gen.anyInt(), intFunction(gen));
                assertThat(affine.getOption(box)).contains(box.min().x());
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composed affines obey the laws and match only when both match")
        void composed(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Affine<List<List<Integer>>, List<List<Integer>>, List<Integer>, List<Integer>> outer =
                        Affine.of("outer", l -> l.isEmpty() ? Optional.empty() : Optional.of(l.get(0)), (l, v) -> {
                            if (l.isEmpty()) {
                                return l;
                            }
                            final List<List<Integer>> copy = new ArrayList<>(l);
                            copy.set(0, v);
                            return List.copyOf(copy);
                        });
                final Affine<List<List<Integer>>, List<List<Integer>>, Integer, Integer> headOfHead =
                        outer.compose(HEAD);
                final List<List<Integer>> source = List.copyOf(gen.listOf(3, () -> ints(gen)));
                assertAffineLaws(headOfHead, source, gen.anyInt(), gen.anyInt(), intFunction(gen));
                final Optional<Integer> expected = source.isEmpty() || source.get(0).isEmpty()
                        ? Optional.empty() : Optional.of(source.get(0).get(0));
                assertThat(headOfHead.getOption(source)).isEqualTo(expected);
            });
        }
    }

    @Nested
    @DisplayName("Traversal")
    class TraversalLaws {

        private static <S, A> void assertTraversalLaws(@NotNull final Traversal<S, S, A, A> traversal,
                                                       @NotNull final S source,
                                                       @NotNull final A value,
                                                       @NotNull final Function<A, A> f,
                                                       @NotNull final Function<A, A> g) {
            final List<A> foci = traversal.toList(source);
            assertThat(traversal.modify(source, Function.identity())).isEqualTo(source);
            assertThat(traversal.modify(traversal.modify(source, f), g))
                    .isEqualTo(traversal.modify(source, f.andThen(g)));
            assertThat(traversal.toList(traversal.modify(source, f)))
                    .isEqualTo(foci.stream().map(f).toList());
            final List<A> set = traversal.toList(traversal.set(source, value));
            assertThat(set).hasSize(foci.size());
            assertThat(set).allMatch(value::equals);
            assertThat(traversal.getAll(source).toList()).isEqualTo(foci);
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("traversals of a list and of a record obey identity, composition and the focus count")
        void basicTraversals(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                assertTraversalLaws(EACH, ints(gen), gen.anyInt(), intFunction(gen), intFunction(gen));
                assertTraversalLaws(CORNERS, box(gen), point(gen), p -> new Point(p.y(), p.x()),
                        p -> new Point(p.x(), 0));
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composed traversals and traversals from lenses obey the laws")
        void composedTraversals(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Traversal<Box, Box, Integer, Integer> cornerXs = CORNERS.compose(Traversal.fromLens(X));
                final Traversal<List<List<Integer>>, List<List<Integer>>, Integer, Integer> nested =
                        Traversal.<List<List<Integer>>, List<Integer>>of("rows", List::stream,
                                (l, f) -> l.stream().map(f).toList()).compose(EACH);
                final Box box = box(gen);
                final List<List<Integer>> rows = List.copyOf(gen.listOf(4, () -> ints(gen)));
                assertTraversalLaws(cornerXs, box, gen.anyInt(), intFunction(gen), intFunction(gen));
                assertTraversalLaws(nested, rows, gen.anyInt(), intFunction(gen), intFunction(gen));
                assertTraversalLaws(Traversal.fromLens(LABEL), box, gen.string(2), s -> s + "x", String::strip);
                assertThat(cornerXs.toList(box)).containsExactly(box.min().x(), box.max().x());
                assertThat(nested.toList(rows)).isEqualTo(rows.stream().flatMap(List::stream).toList());
            });
        }
    }

    @Nested
    @DisplayName("Getter")
    class GetterLaws {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("composition of getters is composition of functions, and a getter of a lens reads like it")
        void composition(final long seed) {
            Gen.forAll(seed, CASES, (gen, i) -> {
                final Getter<Box, Point> min = Getter.fromLens(MIN);
                final Getter<Point, Integer> x = Getter.of("x", Point::x);
                final Getter<Integer, String> show = Getter.of("show", String::valueOf);
                final Box box = box(gen);
                assertThat(min.compose(x).compose(show).get(box)).isEqualTo(String.valueOf(box.min().x()));
                assertThat(min.compose(x.compose(show)).get(box)).isEqualTo(min.compose(x).compose(show).get(box));
                assertThat(min.compose(x).compose(show).id()).isEqualTo(min.compose(x.compose(show)).id());
                assertThat(min.get(box)).isEqualTo(MIN.get(box));
            });
        }
    }

    @Nested
    @DisplayName("identity")
    class Identity {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("Optic.identity composed with an optic returns that optic")
        void identityIsNeutral(final long seed) {
            Gen.forAll(seed, 20, (gen, i) -> {
                final Optic<Integer, Integer, Integer, Integer> iso = intIso(gen, 2);
                assertThat(Optic.<Integer>identity().compose(iso)).isSameAs(iso);
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("Iso.identity obeys the iso laws")
        void isoIdentity(final long seed) {
            final Supplier<Iso<Integer, Integer, Integer, Integer>> identity = Iso::identity;
            Gen.forAll(seed, CASES, (gen, i) -> assertIsoLaws(identity.get(), gen.anyInt(), gen.anyInt(),
                    gen.anyInt(), intFunction(gen)));
        }
    }

    private record Point(int x, int y) {
    }

    private record Box(@NotNull Point min, @NotNull Point max, @NotNull String label) {
    }

    private sealed interface Shape permits Circle, Rect {
    }

    private record Circle(int radius) implements Shape {
    }

    private record Rect(int width, int height) implements Shape {
    }
}
