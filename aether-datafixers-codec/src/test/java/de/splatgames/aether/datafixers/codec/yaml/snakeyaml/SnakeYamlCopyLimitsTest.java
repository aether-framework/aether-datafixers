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

package de.splatgames.aether.datafixers.codec.yaml.snakeyaml;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the limits of the copies that {@link SnakeYamlOps} makes of plain Java collections.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Limits of the copies of SnakeYamlOps")
class SnakeYamlCopyLimitsTest {

    private static final SnakeYamlOps OPS = SnakeYamlOps.INSTANCE;

    private static final String TOO_DEEP = "Lists and maps are nested deeper than " + SnakeYamlOps.MAX_DEPTH + " levels";

    /**
     * Nests lists {@code depth} levels deep around the number 1.
     */
    private static Object nestedLists(final int depth) {
        Object value = 1;
        for (int i = 0; i < depth; i++) {
            final List<Object> list = new ArrayList<>();
            list.add(value);
            value = list;
        }
        return value;
    }

    @Nested
    @DisplayName("A value nested deeper than MAX_DEPTH")
    class TooDeep {

        @Test
        @DisplayName("is an error result of mergeToList and mergeToMap")
        void mergeReportsAnError() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH + 1);

            assertThat(OPS.mergeToList(new ArrayList<>(), deep).error()).contains(TOO_DEEP);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), "key", deep).error()).contains(TOO_DEEP);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), Map.of("key", deep)).error()).contains(TOO_DEEP);
        }

        @Test
        @DisplayName("is an IllegalArgumentException of set, as documented")
        void setThrowsTheDocumentedException() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH + 1);

            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "key", deep))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(TOO_DEEP);
        }

        @Test
        @DisplayName("is copied by the merges if it is exactly MAX_DEPTH deep")
        void atTheLimitIsCopied() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH);

            assertThat(OPS.mergeToList(new ArrayList<>(), deep).result()).contains(List.of(deep));
        }
    }
}
