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

import de.splatgames.aether.datafixers.api.internal.SharedReads;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The count of values that a conversion into a tree of Gson or Jackson makes before it builds the tree: exactly at and
 * beyond {@link Conversions#MAX_REPEATED_VALUES} and {@link Conversions#MAX_REPEAT_FACTOR}, for lists and for maps,
 * whose keys count on neither side.
 */
@DisplayName("Count of the values of a conversion into a tree")
class MaterializedTest {

    /**
     * Returns a list that holds the same value at {@code places} places.
     */
    private static List<Object> places(final Object shared, final int places) {
        final List<Object> list = new ArrayList<>(places);
        for (int i = 0; i < places; i++) {
            list.add(shared);
        }
        return list;
    }

    /**
     * Returns a list of {@code size} distinct numbers.
     */
    private static List<Object> numbers(final int size) {
        return IntStream.range(0, size).boxed().collect(Collectors.toList());
    }

    /**
     * Returns a map of {@code size} fields with distinct numbers.
     */
    private static Map<String, Object> fields(final int size) {
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            map.put("f" + i, i);
        }
        return map;
    }

    @Test
    @DisplayName("a list in many places may make exactly the fixed number of values, and not one more")
    void listsAtTheFixedLimit() {
        // the outer list and 4,649 places of a list with 2,150 numbers: 1 + 4,649 * 2,151 values
        final List<Object> atLimit = places(numbers(2_150), 4_649);
        final List<Object> beyond = new ArrayList<>(atLimit);
        beyond.add(List.of());

        assertThatCode(() -> Materialized.check(SnakeYamlOps.INSTANCE, atLimit)).doesNotThrowAnyException();
        assertThatThrownBy(() -> Materialized.check(SnakeYamlOps.INSTANCE, beyond))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lists and maps that occur more than once would make " + (Conversions.MAX_REPEATED_VALUES + 1)
                        + " values; the limit is " + Conversions.MAX_REPEATED_VALUES + ", the larger of "
                        + Conversions.MAX_REPEATED_VALUES + " and " + Conversions.MAX_REPEAT_FACTOR
                        + " times the distinct values");
    }

    @Test
    @DisplayName("a map in many places counts its values and not its keys")
    void mapsAtTheFixedLimit() {
        final List<Object> atLimit = places(fields(2_150), 4_649);
        final List<Object> beyond = new ArrayList<>(atLimit);
        beyond.add(Map.of());

        assertThatCode(() -> Materialized.check(SnakeYamlOps.INSTANCE, atLimit)).doesNotThrowAnyException();
        assertThatThrownBy(() -> Materialized.check(SnakeYamlOps.INSTANCE, beyond))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("would make " + (Conversions.MAX_REPEATED_VALUES + 1) + " values");
    }

    @Test
    @DisplayName("a large input may make up to the factor times its distinct values")
    void atTheFactor() {
        // 3,000,002 distinct values; four places make 12,000,005 values, five places 15,000,006
        final List<Object> shared = numbers(3_000_000);

        assertThatCode(() -> Materialized.check(SnakeYamlOps.INSTANCE, places(shared, 4))).doesNotThrowAnyException();
        assertThatThrownBy(() -> Materialized.check(SnakeYamlOps.INSTANCE, places(shared, 5)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("would make 15000006 values; the limit is 12000008");
    }

    @Test
    @DisplayName("entries that share a default map count its fields as their values, as the entries do")
    void sharedDefaultMapInEntries() {
        // each entry: the map, its id, and the default with its 10 values; 2 distinct values per entry
        final Map<String, Object> pos = fields(10);
        final List<Object> entries = new ArrayList<>();
        for (int i = 0; i < 800_000; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", i);
            entry.put("pos", pos);
            entries.add(entry);
        }

        assertThatThrownBy(() -> Materialized.check(SnakeYamlOps.INSTANCE, entries))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("would make 10400001 values; the limit is 10000000");
    }

    @Test
    @DisplayName("a list that contains itself is refused")
    void containsItself() {
        final List<Object> list = new ArrayList<>();
        list.add(list);

        assertThatThrownBy(() -> Materialized.check(SnakeYamlOps.INSTANCE, list))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A list or map contains itself");
    }

    @Test
    @DisplayName("a tally refuses the input whose values bring the sum of all inputs over the limit")
    void tallyAddsUp() {
        final SharedReads.Tally<Object> tally = Materialized.newTally();
        final List<Object> shared = List.of(List.of("a", "b", "c")); // 5 values

        assertThat(tally.refuseRead(Collections.nCopies(1_000_000, shared))).isNull(); // 5,000,001 values
        assertThat(tally.refuseRead(Collections.nCopies(1_000_000, shared)))
                .isEqualTo("Lists and maps that occur more than once would make 10000002 values; "
                        + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
    }

    @Test
    @DisplayName("a tally refuses the sum of inputs that share lists, and every input after the refusal")
    void tallyRefusesSharedSum() {
        final SharedReads.Tally<Object> tally = Materialized.newTally();
        final List<Object> shared = List.of(List.of("a", "b", "c"));
        final List<Object> input = Collections.nCopies(1_200_000, shared); // 6,000,001 values

        assertThat(tally.refuseRead(input)).isNull();
        final String refusal = tally.refuseRead(input);

        assertThat(refusal).isEqualTo("Lists and maps that occur more than once would make 12000002 values; "
                + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
        assertThat(tally.refuseRead("x")).isEqualTo(refusal);
    }

    @Test
    @DisplayName("a tally accepts many distinct values beyond the smallest limit, and refuses a list that contains itself")
    void tallyDistinctAndItself() {
        final SharedReads.Tally<Object> tally = Materialized.newTally();
        final List<Object> self = new ArrayList<>();
        self.add(self);

        assertThat(tally.refuseRead(Collections.nCopies(6_000_000, "x"))).isNull();
        assertThat(tally.refuseRead(Collections.nCopies(6_000_000, "y"))).isNull();
        assertThat(tally.refuseRead(self)).isEqualTo("A list or map contains itself");
    }
}
