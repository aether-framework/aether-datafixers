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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.testsupport.Gen;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Laws of {@link Finder}, checked on generated trees of maps, lists and primitives.
 *
 * <p>Where a finder finds a value, it behaves like a lens: setting what it got changes nothing, getting what was set
 * returns it, and the second of two sets wins. Where it finds nothing, {@code get} returns {@code null} and
 * {@code set} returns the root unchanged.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Finder laws")
class FinderLawsTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.api.testsupport.Gen#seeds";
    private static final int CASES = 300;
    private static final String[] KEYS = {"a", "b", "c", "d"};

    /**
     * Returns a tree of TestOps values; maps use a few fixed keys, so that generated finders often find something.
     */
    @NotNull
    static Object tree(@NotNull final Gen gen, final int depth) {
        final int kind = depth <= 0 ? gen.nextInt(4) : gen.nextInt(6);
        return switch (kind) {
            case 0 -> gen.anyInt();
            case 1 -> gen.string(3);
            case 2 -> gen.nextBoolean();
            case 3 -> gen.finiteDouble();
            case 4 -> List.copyOf(gen.listOf(4, () -> tree(gen, depth - 1)));
            default -> {
                final Map<String, Object> map = new LinkedHashMap<>();
                final int size = gen.nextInt(4);
                for (int i = 0; i < size; i++) {
                    map.put(gen.oneOf(KEYS), tree(gen, depth - 1));
                }
                yield map;
            }
        };
    }

    @NotNull
    private static Finder<Object> finder(@NotNull final Gen gen, final int depth) {
        final Finder<Object> step = switch (gen.nextInt(5)) {
            case 0, 1 -> Finder.field(gen.oneOf(KEYS));
            case 2, 3 -> Finder.index(gen.nextInt(4));
            default -> Finder.identity();
        };
        if (depth <= 0 || gen.chance(0.5)) {
            return step;
        }
        return step.then(finder(gen, depth - 1));
    }

    @NotNull
    private static Dynamic<Object> dynamic(@NotNull final Object value) {
        return new Dynamic<>(TestOps.INSTANCE, value);
    }

    @Nullable
    private static Object value(@Nullable final Dynamic<?> dynamic) {
        return dynamic == null ? null : dynamic.value();
    }

    private static void assertFinderLaws(@NotNull final Finder<?> finder,
                                         @NotNull final Dynamic<Object> root,
                                         @NotNull final Dynamic<Object> a,
                                         @NotNull final Dynamic<Object> b) {
        final Dynamic<?> found = finder.get(root);
        if (found == null) {
            assertThat(finder.getOptional(root)).isEmpty();
            assertThat(value(finder.update(root, d -> a))).isEqualTo(root.value());
            return;
        }
        assertThat(value(finder.set(root, found))).as("get-set of %s", finder.id()).isEqualTo(root.value());
        final Dynamic<?> setA = finder.set(root, a);
        assertThat(value(finder.get(setA))).as("set-get of %s", finder.id()).isEqualTo(a.value());
        assertThat(value(finder.set(setA, b))).as("set-set of %s", finder.id())
                .isEqualTo(value(finder.set(root, b)));
        assertThat(value(finder.update(root, d -> a))).isEqualTo(setA.value());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("generated finder paths obey the lens laws where they find a value")
    void generatedPaths(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final Finder<Object> finder = finder(gen, 4);
            final Dynamic<Object> root = dynamic(tree(gen, 4));
            assertFinderLaws(finder, root, dynamic(tree(gen, 2)), dynamic(tree(gen, 2)));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("field finds exactly the map entry, and leaves a value that is no map unchanged")
    void fieldMatchesModel(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final String key = gen.oneOf(KEYS);
            final Object root = tree(gen, 2);
            final Object expected = root instanceof Map<?, ?> map ? map.get(key) : null;
            assertThat(value(Finder.field(key).get(dynamic(root)))).isEqualTo(expected);
            if (!(root instanceof Map<?, ?>)) {
                assertThat(value(Finder.field(key).set(dynamic(root), dynamic(1)))).isSameAs(root);
            } else {
                final Map<String, Object> model = new LinkedHashMap<>();
                ((Map<?, ?>) root).forEach((k, v) -> model.put((String) k, v));
                model.put(key, 1);
                assertThat(value(Finder.field(key).set(dynamic(root), dynamic(1)))).isEqualTo(model);
            }
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("index finds exactly the list element, and leaves everything else unchanged")
    void indexMatchesModel(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final int index = gen.nextInt(5);
            final Object root = tree(gen, 2);
            final Object expected = root instanceof List<?> list && index < list.size() ? list.get(index) : null;
            assertThat(value(Finder.index(index).get(dynamic(root)))).isEqualTo(expected);
            if (expected == null) {
                assertThat(value(Finder.index(index).set(dynamic(root), dynamic("x")))).isEqualTo(root);
            }
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("identity is neutral on both sides of then")
    void identityIsNeutral(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final Finder<Object> finder = finder(gen, 3);
            final Dynamic<Object> root = dynamic(tree(gen, 3));
            final Dynamic<Object> value = dynamic(tree(gen, 1));
            assertThat(value(Finder.identity().then(finder).get(root))).isEqualTo(value(finder.get(root)));
            assertThat(value(finder.then(Finder.identity()).get(root))).isEqualTo(value(finder.get(root)));
            assertThat(value(Finder.identity().then(finder).set(root, value)))
                    .isEqualTo(value(finder.set(root, value)));
            assertThat(value(finder.then(Finder.identity()).set(root, value)))
                    .isEqualTo(value(finder.set(root, value)));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("then is associative")
    void thenIsAssociative(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final Finder<Object> f = finder(gen, 1);
            final Finder<Object> g = finder(gen, 1);
            final Finder<Object> h = finder(gen, 1);
            final Dynamic<Object> root = dynamic(tree(gen, 4));
            final Dynamic<Object> value = dynamic(tree(gen, 1));
            final Finder<Object> left = f.then(g).then(h);
            final Finder<Object> right = f.then(g.then(h));
            assertThat(left.id()).isEqualTo(right.id());
            assertThat(value(left.get(root))).isEqualTo(value(right.get(root)));
            assertThat(value(left.set(root, value))).isEqualTo(value(right.set(root, value)));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("remainder and the excluded fields together give back the whole map")
    void remainderPartitionsTheMap(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final Object root = tree(gen, 2);
            final String[] excluded = gen.listOf(3, () -> gen.oneOf(KEYS)).toArray(new String[0]);
            final Finder<Object> remainder = Finder.remainder(excluded);
            final Dynamic<?> rest = remainder.get(dynamic(root));
            if (!(root instanceof Map<?, ?> map)) {
                assertThat(rest).isNull();
                return;
            }
            final Map<Object, Object> expected = new LinkedHashMap<>(map);
            expected.keySet().removeAll(List.of(excluded));
            assertThat(value(rest)).isEqualTo(expected);
            assertThat(value(remainder.set(dynamic(root), java.util.Objects.requireNonNull(rest)))).isEqualTo(root);
        });
    }

    @Test
    @DisplayName("remainder accepts a field name that is listed twice")
    void remainderAcceptsDuplicateNames() {
        final Dynamic<Object> root = dynamic(Map.of("a", 1, "b", 2));

        final Dynamic<?> rest = Finder.remainder("a", "a").get(root);

        assertThat(value(rest)).isEqualTo(Map.of("b", 2));
    }

    @Test
    @DisplayName("a field finder followed by identity adds a missing field, like the field finder alone")
    void identityOnTheRightAddsMissingField() {
        final Dynamic<Object> root = dynamic(Map.of("b", 2));

        final Dynamic<?> updated = Finder.field("a").then(Finder.identity()).set(root, dynamic(1));

        assertThat(value(updated)).isEqualTo(Map.of("a", 1, "b", 2));
    }
}
