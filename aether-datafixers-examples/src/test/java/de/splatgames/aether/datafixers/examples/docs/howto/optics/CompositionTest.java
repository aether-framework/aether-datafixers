/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.howto.optics;

import de.splatgames.aether.datafixers.api.optic.Affine;
import de.splatgames.aether.datafixers.api.optic.Getter;
import de.splatgames.aether.datafixers.api.optic.Iso;
import de.splatgames.aether.datafixers.api.optic.Lens;
import de.splatgames.aether.datafixers.api.optic.Optic;
import de.splatgames.aether.datafixers.api.optic.Prism;
import de.splatgames.aether.datafixers.api.optic.Traversal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every pair of the composition table. The declared types are part of the test. */
class CompositionTest {

    private static final Iso<String, String, String, String> ISO =
            Iso.of("iso", text -> text, text -> text);
    private static final Lens<String, String, String, String> LENS =
            Lens.of("lens", text -> text, (text, value) -> value);
    private static final Prism<String, String, String, String> PRISM =
            Prism.of("prism", Optional::of, text -> text);
    private static final Affine<String, String, String, String> AFFINE =
            Affine.of("affine", Optional::of, (text, value) -> value);
    private static final Traversal<String, String, String, String> TRAVERSAL =
            Traversal.of("traversal", Stream::of, (text, change) -> change.apply(text));

    @Test
    void pairsThatCompose() {
        Iso<String, String, String, String> isoIso = ISO.compose(ISO);
        Lens<String, String, String, String> isoLens = ISO.compose(LENS);
        Prism<String, String, String, String> isoPrism = ISO.compose(PRISM);
        Lens<String, String, String, String> lensIso = LENS.compose(ISO);
        Lens<String, String, String, String> lensLens = LENS.compose(LENS);
        Prism<String, String, String, String> prismIso = PRISM.compose(ISO);
        Prism<String, String, String, String> prismPrism = PRISM.compose(PRISM);
        Affine<String, String, String, String> affineAffine = AFFINE.compose(AFFINE);
        Traversal<String, String, String, String> traversals = TRAVERSAL.compose(TRAVERSAL);

        assertThat(Stream.of(isoIso, isoLens, isoPrism, lensIso, lensLens, prismIso, prismPrism,
                affineAffine, traversals).map(Optic::id))
                .containsExactly("iso.iso", "iso.lens", "iso.prism", "lens.iso", "lens.lens",
                        "prism.iso", "prism.prism", "affine.affine", "traversal.traversal");
        assertThat(isoLens).isNotInstanceOf(Prism.class);
        assertThat(lensIso).isNotInstanceOf(Iso.class);
        assertThat(prismIso).isNotInstanceOf(Iso.class);
    }

    @ParameterizedTest
    @MethodSource("otherPairs")
    void allOtherPairsCompileAndThrow(
            Optic<String, String, String, String> first,
            Optic<String, String, String, String> second) {
        assertThatThrownBy(() -> first.compose(second))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    static Stream<List<Optic<String, String, String, String>>> pairs() {
        List<Optic<String, String, String, String>> all =
                List.of(ISO, LENS, PRISM, AFFINE, TRAVERSAL);
        return all.stream().flatMap(first -> all.stream().map(second -> List.of(first, second)));
    }

    static Stream<Object[]> otherPairs() {
        List<String> composing = List.of("iso.iso", "iso.lens", "iso.prism", "lens.iso", "lens.lens",
                "prism.iso", "prism.prism", "affine.affine", "traversal.traversal");
        return pairs()
                .filter(pair -> !composing.contains(pair.get(0).id() + "." + pair.get(1).id()))
                .map(List::toArray);
    }

    @Test
    void theOtherPairsAreSixteen() {
        assertThat(otherPairs()).hasSize(16);
        // The same pairs with their own types: the compiler accepts them too.
        assertThatThrownBy(() -> LENS.compose(PRISM))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> TRAVERSAL.compose(LENS))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ISO.compose(AFFINE))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> AFFINE.compose(ISO))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void gettersComposeWithGetters() {
        Getter<String, Integer> length = Getter.of("length", String::length);
        Getter<Integer, Boolean> even = Getter.of("even", number -> number % 2 == 0);

        assertThat(length.compose(even).get("dark")).isTrue();
        assertThat(Getter.fromLens(LENS).compose(length).id()).isEqualTo("lens.length");
    }

    @Test
    void conversions() {
        Affine<String, String, String, String> lensAsAffine = Affine.fromLens(LENS);
        Affine<String, String, String, String> isoAsAffine = Affine.fromLens(ISO);
        Affine<String, String, String, String> prismAsAffine =
                Affine.of(PRISM.id(), PRISM::getOption, PRISM::set);
        Traversal<String, String, String, String> lensAsTraversal = Traversal.fromLens(LENS);
        Traversal<String, String, String, String> isoAsTraversal = Traversal.fromLens(ISO);
        Traversal<String, String, String, String> affineAsTraversal = Traversal.of(
                AFFINE.id(), text -> AFFINE.getOption(text).stream(), AFFINE::modify);
        Traversal<String, String, String, String> prismAsTraversal = Traversal.of(
                PRISM.id(), text -> PRISM.getOption(text).stream(), PRISM::modify);

        assertThat(lensAsAffine.compose(isoAsAffine).compose(prismAsAffine).compose(AFFINE).id())
                .isEqualTo("lens.iso.prism.affine");
        assertThat(lensAsTraversal.compose(isoAsTraversal).compose(affineAsTraversal)
                .compose(prismAsTraversal).modify("dark", String::toUpperCase)).isEqualTo("DARK");
    }
}
