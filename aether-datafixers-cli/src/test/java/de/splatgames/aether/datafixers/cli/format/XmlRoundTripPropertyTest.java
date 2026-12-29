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

package de.splatgames.aether.datafixers.cli.format;

import com.fasterxml.jackson.databind.JsonNode;
import de.splatgames.aether.datafixers.cli.testsupport.TreeGenerator;
import de.splatgames.aether.datafixers.cli.testsupport.TreeGenerator.Feature;
import de.splatgames.aether.datafixers.cli.testsupport.TreeGenerator.Profile;
import de.splatgames.aether.datafixers.cli.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Writes generated XML-shaped trees with the XML handler and reads them back.
 *
 * <p>XML holds only text, elements and repeated elements, so the trees are maps of simple names with text, maps
 * and lists of two or more elements. Reading back what the handler wrote gives the same tree; writing through
 * {@link FormatHandler#serialize(Object, String, boolean)} keeps the root name of the source; and an element that
 * has both text and children is refused with the documented message.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("XML handler reads back what it writes")
class XmlRoundTripPropertyTest {

    private static final int SEEDS = 400;

    private static final Profile TEXT_ONLY = Profile.of(0);

    private final XmlJacksonFormatHandler handler = new XmlJacksonFormatHandler();

    @Test
    @DisplayName("generated element trees come back, compact and indented, with the root name of the source")
    void generatedTrees() {
        for (long seed = 1; seed <= SEEDS; seed++) {
            final SplittableRandom random = new SplittableRandom(seed);
            final TreeGenerator text = new TreeGenerator(TEXT_ONLY, seed);
            final Map<String, Object> raw = element(random, text, 0);
            final Object expected = Trees.canonical(raw);
            final JsonNode tree = Trees.build(this.handler.ops(), raw);
            final String root = "root" + seed;
            for (final boolean pretty : new boolean[]{false, true}) {
                final String where = "seed " + seed + (pretty ? ", indented" : ", compact");
                final String written = this.handler.serialize(tree, "<" + root + "/>", pretty);
                final JsonNode back = this.handler.parse(written);
                final Object actual = Trees.canonical(this.handler.ops(), back);
                if (!actual.equals(expected)) {
                    fail(where + ": " + Trees.mismatch(expected, actual) + "\nwritten:\n" + written);
                }
                assertThat(written).as(where).contains("<" + root + ">");
                assertThat(this.handler.serialize(back, written, pretty)).as(where + ": written again")
                        .isEqualTo(written);
            }
        }
    }

    @Test
    @DisplayName("an element with text and an attribute or a child is refused with the documented message")
    void mixedContentIsRefused() {
        for (final String xml : List.of("<r><a x=\"1\">t</a></r>", "<r><a>t<b>u</b></a></r>",
                "<r><l><a>1</a></l><l x=\"2\">t</l></r>")) {
            final JsonNode data = this.handler.parse(xml);
            for (final boolean pretty : new boolean[]{false, true}) {
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> this.handler.serialize(data, xml, pretty))
                        .as(xml)
                        .isInstanceOf(IllegalArgumentException.class)
                        .hasMessageStartingWith("An element with both text and attributes or child elements");
            }
        }
    }

    @Test
    @DisplayName("text with spaces around it, and empty text, survive a migration's round trip")
    void spacesAroundText() {
        final JsonNode data = this.handler.parse("<r><a> x </a><b>\tt\n</b><c></c><d>  </d></r>");

        final String written = this.handler.serialize(data, "<r/>", false);

        assertThat(Trees.canonical(this.handler.ops(), this.handler.parse(written)))
                .as(written).isEqualTo(Trees.canonical(this.handler.ops(), data));
    }

    /** A map of simple names with text, elements and repeated elements. */
    @NotNull
    private static Map<String, Object> element(@NotNull final SplittableRandom random,
                                               @NotNull final TreeGenerator text, final int depth) {
        final Map<String, Object> element = new LinkedHashMap<>();
        final int size = random.nextInt(1, 5);
        for (int i = 0; i < size; i++) {
            element.put("k" + random.nextInt(100), value(random, text, depth + 1, true));
        }
        return element;
    }

    @NotNull
    private static Object value(@NotNull final SplittableRandom random, @NotNull final TreeGenerator text,
                                final int depth, final boolean listAllowed) {
        final int kind = random.nextInt(depth >= 4 ? 1 : listAllowed ? 3 : 2);
        if (kind == 0) {
            return text.text();
        }
        if (kind == 1) {
            return element(random, text, depth);
        }
        final List<Object> list = new ArrayList<>();
        final boolean maps = random.nextBoolean();
        final int size = random.nextInt(2, 4);
        for (int i = 0; i < size; i++) {
            list.add(maps ? element(random, text, depth + 1) : value(random, text, 4, false));
        }
        return list;
    }
}
