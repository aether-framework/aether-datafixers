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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.Finder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Finder.field(..).set")
class FinderSetTest {

    private static final String FORMATS = "de.splatgames.aether.datafixers.codec.types.Formats#all";
    private static final Finder<?> WIDTH = Finder.field("window").then(Finder.field("width"));

    private static void assertSet(final Function<String, Dynamic<?>> json, final Finder<?> finder,
                                  final String data, final String expected) {
        assertThat((Object) finder.set(json.apply(data), json.apply("800")).value()).as(data)
                .isEqualTo(json.apply(expected).value());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("leaves a parent that is not an object unchanged")
    void keepsOtherParents(final String format, final Function<String, Dynamic<?>> json) {
        for (final String parent : new String[]{"\"640x480\"", "[640,480]", "7", "true", "null"}) {
            final String data = "{\"window\":" + parent + "}";
            assertSet(json, WIDTH, data, data);
            assertSet(json, Finder.field("width"), parent, parent);
        }
        final String list = "{\"recent\":[\"notes.md\"]}";
        assertSet(json, Finder.field("recent").then(Finder.index(0)).then(Finder.field("path")), list, list);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("adds or replaces a field of an object, but creates no parents")
    void setsFieldsOfObjects(final String format, final Function<String, Dynamic<?>> json) {
        assertSet(json, WIDTH, "{\"window\":{}}", "{\"window\":{\"width\":800}}");
        assertSet(json, WIDTH, "{\"window\":{\"width\":1,\"x\":2}}", "{\"window\":{\"width\":800,\"x\":2}}");
        assertSet(json, WIDTH, "{\"a\":1}", "{\"a\":1}");
    }
}
