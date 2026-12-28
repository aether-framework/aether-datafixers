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

import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks how {@link SnakeYamlOps#createMap(Stream)} writes keys that are no texts.
 */
@DisplayName("SnakeYamlOps.createMap with keys that are no texts")
class SnakeYamlKeyTextTest {

    private static final String MESSAGE = "The keys of a map that are lists or maps would be written with more than "
            + Conversions.MAX_KEY_TEXT + " characters";

    private static Object keyOf(final Object key) {
        final Map<?, ?> map = (Map<?, ?>) SnakeYamlOps.INSTANCE.createMap(Stream.of(Pair.of(key, "v")));
        return map.keySet().iterator().next();
    }

    @Test
    @DisplayName("writes lists, maps and numbers as toString does")
    void sameAsToString() {
        final Map<Object, Object> inner = new LinkedHashMap<>();
        inner.put("a", List.of(1, 2.5, true));
        inner.put(List.of("k"), null);
        final List<Object> key = new ArrayList<>(List.of("x", inner, List.of(), Map.of(), new BigInteger("12345678901234567890")));

        assertThat(keyOf(key)).isEqualTo(key.toString());
        assertThat(keyOf(7)).isEqualTo("7");
        assertThat(keyOf(new BigInteger("98765432109876543210"))).isEqualTo("98765432109876543210");
    }

    @Test
    @DisplayName("writes a list that holds itself as toString does")
    void holdsItself() {
        final List<Object> key = new ArrayList<>();
        key.add("a");
        key.add(key);

        assertThat(keyOf(key)).isEqualTo(key.toString());
    }

    @Test
    @DisplayName("refuses a key that would be longer than MAX_KEY_TEXT characters")
    void tooLong() {
        final List<Object> key = new ArrayList<>(Collections.nCopies(Conversions.MAX_KEY_TEXT / 10, "x".repeat(10)));

        assertThatThrownBy(() -> keyOf(key)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MESSAGE);
    }

    @Test
    @DisplayName("counts the closing brackets of a key")
    void closingBrackets() {
        final List<Object> exact = new ArrayList<>(List.of("x".repeat(Conversions.MAX_KEY_TEXT - 2)));
        final List<Object> longer = new ArrayList<>(List.of("x".repeat(Conversions.MAX_KEY_TEXT - 1)));

        assertThat(keyOf(exact).toString()).hasSize(Conversions.MAX_KEY_TEXT);
        assertThatThrownBy(() -> keyOf(longer)).isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
    }

    @Test
    @DisplayName("refuses keys that would be longer than MAX_KEY_TEXT characters together in one call")
    void tooLongTogether() {
        final List<Object> key = new ArrayList<>(Collections.nCopies(Conversions.MAX_KEY_TEXT / 40, "x".repeat(10)));
        final Stream<Pair<Object, Object>> entries = java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> Pair.of(new ArrayList<>(key), i));

        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.createMap(entries))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
    }
}
