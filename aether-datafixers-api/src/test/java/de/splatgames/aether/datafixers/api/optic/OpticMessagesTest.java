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
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Composition and messages of optics")
class OpticMessagesTest {

    private static final Iso<String, String, String, String> ISO = Iso.of("iso", x -> x, x -> x);
    private static final Lens<String, String, String, String> LENS = Lens.of("lens", x -> x, (x, y) -> y);
    private static final Prism<String, String, String, String> PRISM = Prism.of("prism", Optional::of, x -> x);
    private static final Affine<String, String, String, String> AFFINE =
            Affine.of("affine", Optional::of, (x, y) -> y);
    private static final Traversal<String, String, String, String> TRAVERSAL =
            Traversal.of("traversal", Stream::of, (x, f) -> f.apply(x));

    private static void assertMessage(final Optic<String, String, String, String> first,
                                      final Optic<String, String, String, String> second,
                                      final String message) {
        assertThatThrownBy(() -> first.compose(second))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage(message);
    }

    @Test
    @DisplayName("the message names kind and id of both optics")
    void messageNamesBothOptics() {
        assertMessage(ISO, AFFINE, "Cannot compose Iso 'iso' with Affine 'affine'");
        assertMessage(ISO.compose(ISO), TRAVERSAL, "Cannot compose Iso 'iso.iso' with Traversal 'traversal'");
        assertMessage(LENS, PRISM, "Cannot compose Lens 'lens' with Prism 'prism'");
        assertMessage(LENS.compose(LENS), PRISM, "Cannot compose Lens 'lens.lens' with Prism 'prism'");
        assertMessage(PRISM, LENS, "Cannot compose Prism 'prism' with Lens 'lens'");
        assertMessage(PRISM.compose(PRISM), LENS, "Cannot compose Prism 'prism.prism' with Lens 'lens'");
        assertMessage(AFFINE, ISO, "Cannot compose Affine 'affine' with Iso 'iso'");
        assertMessage(AFFINE.compose(AFFINE), ISO, "Cannot compose Affine 'affine.affine' with Iso 'iso'");
        assertMessage(TRAVERSAL, LENS, "Cannot compose Traversal 'traversal' with Lens 'lens'");
        assertMessage(TRAVERSAL.compose(TRAVERSAL), LENS,
                "Cannot compose Traversal 'traversal.traversal' with Lens 'lens'");
        assertMessage(LENS, Optic.identity(), "Cannot compose Lens 'lens' with Optic 'identity'");
    }

    @Test
    @DisplayName("a prism composes with an affine after the conversion")
    void prismAsAffine() {
        final Affine<String, String, String, String> converted =
                Affine.of(PRISM.id(), PRISM::getOption, PRISM::set);

        assertThat(AFFINE.compose(converted).getOption("a")).contains("a");
    }

    @Test
    @DisplayName("a composed iso composes again through the Optic type")
    void composedIsoComposesAgain() {
        final Iso<Integer, Integer, Integer, Integer> iso = Iso.of("plusOne", x -> x + 1, x -> x - 1);
        final Optic<Integer, Integer, Integer, Integer> next = Iso.of("double", x -> x * 2, x -> x / 2);

        final Optic<Integer, Integer, Integer, Integer> composed = iso.compose(iso).compose(next);

        assertThat(composed.id()).isEqualTo("plusOne.plusOne.double");
        assertThat(composed).isInstanceOf(Iso.class);
        final Iso<Integer, Integer, Integer, Integer> result = (Iso<Integer, Integer, Integer, Integer>) composed;
        assertThat(result.to(5)).isEqualTo(14);
        assertThat(result.from(14)).isEqualTo(5);
        assertThat(result.compose((Optic<Integer, Integer, Integer, Integer>) iso).id())
                .isEqualTo("plusOne.plusOne.double.plusOne");
    }

    @Test
    @DisplayName("the other composed optics compose again through the Optic type")
    void otherComposedOpticsComposeAgain() {
        final Optic<String, String, String, String> lens = LENS;
        final Optic<String, String, String, String> prism = PRISM;
        final Optic<String, String, String, String> affine = AFFINE;
        final Optic<String, String, String, String> traversal = TRAVERSAL;

        assertThat(LENS.compose(LENS).compose(lens).id()).isEqualTo("lens.lens.lens");
        assertThat(PRISM.compose(PRISM).compose(prism).id()).isEqualTo("prism.prism.prism");
        assertThat(AFFINE.compose(AFFINE).compose(affine).id()).isEqualTo("affine.affine.affine");
        assertThat(TRAVERSAL.compose(TRAVERSAL).compose(traversal).id())
                .isEqualTo("traversal.traversal.traversal");
        assertThat(ISO.compose(ISO).compose(lens).id()).isEqualTo("iso.iso.lens");
        assertThat(ISO.compose(ISO).compose(prism).id()).isEqualTo("iso.iso.prism");
    }

    @Test
    @DisplayName("Typed.getAt names the path that was not found")
    void getAtNamesThePath() {
        final Typed<Dynamic<?>> typed =
                new Typed<>(Type.PASSTHROUGH, new Dynamic<>(TestOps.INSTANCE, Map.of("b", 1)));

        assertThat(typed.getAt(TestOps.INSTANCE, Finder.field("a")).error())
                .contains("Path not found: field[a]");
        assertThat(typed.getAt(TestOps.INSTANCE, Finder.field("a").then(Finder.index(2))).error())
                .contains("Path not found: field[a].index[2]");
    }
}
