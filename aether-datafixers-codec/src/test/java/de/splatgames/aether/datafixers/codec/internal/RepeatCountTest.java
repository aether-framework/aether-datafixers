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
package de.splatgames.aether.datafixers.codec.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the count that a conversion of SnakeYAML data into Gson or Jackson makes before it builds anything, exactly
 * at its limits: {@link Conversions#MAX_REPEATED_VALUES}, and {@link Conversions#MAX_REPEAT_FACTOR} times the values
 * that occur once. The count builds no tree, so the tests reach the limits with little data.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Count of the copies before a conversion")
class RepeatCountTest {

    /** The places of a collection of 1000 values that copy exactly {@link Conversions#MAX_REPEATED_VALUES} again. */
    private static final int AT_THE_LIMIT = Conversions.MAX_REPEATED_VALUES / 1_000 + 1;

    private static final String ABOVE = "Lists, maps or sets that occur more than once would make more than "
            + Conversions.MAX_REPEATED_VALUES + " values again";

    private static List<Integer> thousandNumbers() {
        return IntStream.range(0, 1_000).boxed().collect(Collectors.toList());
    }

    private static Map<String, Object> thousandEntries() {
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < 1_000; i++) {
            map.put("f" + i, i);
        }
        return map;
    }

    private static List<Object> thousandEmptyMaps() {
        final List<Object> list = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            list.add(new LinkedHashMap<>());
        }
        return list;
    }

    private static void assertLimit(final Supplier<Object> shared) {
        // AT_THE_LIMIT places copy 1000 values again AT_THE_LIMIT - 1 times; one place more is above both limits
        final Object value = shared.get();
        assertThatCode(() -> Conversions.checkRepeats(Collections.nCopies(AT_THE_LIMIT, value)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> Conversions.checkRepeats(Collections.nCopies(AT_THE_LIMIT + 1, value)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(ABOVE);
    }

    @Test
    @DisplayName("a list of 1000 numbers in many places reaches MAX_REPEATED_VALUES exactly")
    void listAtTheLimit() {
        assertLimit(RepeatCountTest::thousandNumbers);
    }

    @Test
    @DisplayName("a map of 1000 entries in many places reaches MAX_REPEATED_VALUES exactly: an entry is one value")
    void mapAtTheLimit() {
        assertLimit(RepeatCountTest::thousandEntries);
    }

    @Test
    @DisplayName("a map of 1000 entries under many keys of a map counts the same")
    void mapInMapAtTheLimit() {
        final Map<String, Object> shared = thousandEntries();
        final Map<String, Object> below = new LinkedHashMap<>();
        for (int i = 0; i < AT_THE_LIMIT; i++) {
            below.put("k" + i, shared);
        }
        final Map<String, Object> above = new LinkedHashMap<>(below);
        above.put("one more", shared);

        assertThatCode(() -> Conversions.checkRepeats(below)).doesNotThrowAnyException();
        assertThatThrownBy(() -> Conversions.checkRepeats(above))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(ABOVE);
    }

    @Test
    @DisplayName("empty maps count as one value each")
    void emptyMapsAtTheLimit() {
        assertLimit(RepeatCountTest::thousandEmptyMaps);
    }

    @Test
    @DisplayName("above MAX_REPEATED_VALUES, the copies may have MAX_REPEAT_FACTOR times the values that occur once")
    void factorAtTheLimit() {
        // 4,000,000 + 1 + places values occur once; 17 places copy 16,000,000 values again, 18 places 17,000,000
        final List<Integer> many = Collections.nCopies(3_000_000, 0);
        final List<Integer> shared = Collections.nCopies(1_000_000, 0);
        final List<Object> below = new ArrayList<>();
        below.add(many);
        below.addAll(Collections.nCopies(17, shared));
        final List<Object> above = new ArrayList<>(below);
        above.add(shared);

        assertThatCode(() -> Conversions.checkRepeats(below)).doesNotThrowAnyException();
        assertThatThrownBy(() -> Conversions.checkRepeats(above))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lists, maps or sets that occur more than once would make more than "
                        + Conversions.MAX_REPEAT_FACTOR + " times as many values again as the 4000019 values that"
                        + " occur once");
    }
}
