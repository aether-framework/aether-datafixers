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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that the copies and conversions of {@link SnakeYamlOps} refuse a map or set with more than 100 keys or
 * elements of one hash code that Java cannot order, and copy every other map and set as before.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("SnakeYamlOps with keys of one hash code that Java cannot order")
class SnakeYamlMixedKeysTest {

    private static final String MAP_MESSAGE =
            "A map has more than 100 keys with the same hash code that Java cannot keep apart quickly";

    private static final String SET_MESSAGE =
            "A set has more than 100 elements with the same hash code that Java cannot keep apart quickly";

    /**
     * Returns a text of 11 pairs, each {@code Aa} or {@code BB} after the bits of {@code i}; all such texts have the
     * same hash code.
     */
    @NotNull
    private static String text(final int i) {
        final StringBuilder text = new StringBuilder();
        for (int k = 0; k < 11; k++) {
            text.append(((i >> k) & 1) == 0 ? "Aa" : "BB");
        }
        return text.toString();
    }

    /**
     * Returns a whole number, different for each {@code i}, with the hash code of the texts of {@link #text(int)}.
     */
    private static long number(final int i) {
        final int hash = text(0).hashCode();
        final long high = 0x10000000L + i;
        return (high << 32) | ((hash ^ (int) high) & 0xFFFFFFFFL);
    }

    /**
     * Returns a map of {@code texts} texts and {@code numbers} numbers of one hash code as keys, as SnakeYAML loads
     * it.
     */
    @NotNull
    private static Map<Object, Object> mixedMap(final int texts, final int numbers) {
        final Map<Object, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < texts; i++) {
            map.put(text(i), i);
        }
        for (int i = 0; i < numbers; i++) {
            map.put(number(i), i);
        }
        return map;
    }

    /**
     * Returns a set of {@code texts} texts and {@code numbers} numbers of one hash code.
     */
    @NotNull
    private static Set<Object> mixedSet(final int texts, final int numbers) {
        return new LinkedHashSet<>(mixedMap(texts, numbers).keySet());
    }

    @Test
    @DisplayName("wrap copies a map of 100 such keys and refuses one of 101, also below the root")
    void wrapMap() {
        assertThat((Map<?, ?>) SnakeYamlOps.wrap(mixedMap(50, 50))).hasSize(100);
        assertThatThrownBy(() -> SnakeYamlOps.wrap(mixedMap(51, 50)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MAP_MESSAGE);
        assertThatThrownBy(() -> SnakeYamlOps.wrap(Map.of("a", List.of(mixedMap(50, 51)))))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MAP_MESSAGE);
    }

    @Test
    @DisplayName("unwrap refuses a map of 101 such keys")
    void unwrapMap() {
        assertThatThrownBy(() -> SnakeYamlOps.unwrap(mixedMap(51, 50)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MAP_MESSAGE);
    }

    @Test
    @DisplayName("set and remove refuse such a map, mergeToMap returns an error, also for the keys of both maps")
    void modifications() {
        final SnakeYamlOps ops = SnakeYamlOps.INSTANCE;
        final Object value = ops.createInt(1);

        assertThatThrownBy(() -> ops.set(mixedMap(51, 50), "x", value))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MAP_MESSAGE);
        assertThatThrownBy(() -> ops.remove(mixedMap(51, 50), "x"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MAP_MESSAGE);
        assertThat(ops.mergeToMap(mixedMap(51, 50), ops.createString("x"), value).error()).contains(MAP_MESSAGE);
        assertThat(ops.mergeToMap(mixedMap(51, 0), mixedMap(0, 50)).error()).contains(MAP_MESSAGE);
        assertThat(ops.mergeToMap(mixedMap(50, 0), mixedMap(0, 50)).result().map(m -> ((Map<?, ?>) m).size()))
                .contains(100);
    }

    @Test
    @DisplayName("a conversion of SnakeYAML data into SnakeYAML copies a set of 100 such elements and refuses 101")
    void convertSet() {
        final SnakeYamlOps ops = SnakeYamlOps.INSTANCE;

        assertThat((Set<?>) ops.convertTo(ops, mixedSet(50, 50))).hasSize(100);
        assertThatThrownBy(() -> ops.convertTo(ops, mixedSet(51, 50)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(SET_MESSAGE);
        assertThatThrownBy(() -> new Dynamic<>(ops, (Object) Map.of("s", mixedSet(50, 51))).convert(ops))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(SET_MESSAGE);
    }

    @Test
    @DisplayName("maps and sets of many texts of one hash code, or of many pairs of text and number, are copied")
    void honestData() {
        final SnakeYamlOps ops = SnakeYamlOps.INSTANCE;
        final Map<Object, Object> texts = mixedMap(2_048, 0);
        final Map<Object, Object> pairs = new LinkedHashMap<>();
        for (int i = 0; i < 2_000; i++) {
            // The text of a number and the number have different hash codes; "a" and 97 have the same
            pairs.put("k" + i, i);
            pairs.put(1_000_000 + i, i);
        }
        pairs.put("a", 1);
        pairs.put(97, 2);
        final DataResult<Object> merged = ops.mergeToMap(SnakeYamlOps.wrap(texts), SnakeYamlOps.wrap(pairs));

        assertThat((Map<?, ?>) SnakeYamlOps.wrap(texts)).hasSize(2_048);
        assertThat((Map<?, ?>) SnakeYamlOps.unwrap(SnakeYamlOps.wrap(pairs))).hasSize(4_002);
        assertThat(merged.result().map(m -> ((Map<?, ?>) m).size())).contains(6_050);
        assertThat((Set<?>) ops.convertTo(ops, new LinkedHashSet<>(texts.keySet()))).hasSize(2_048);
    }
}
