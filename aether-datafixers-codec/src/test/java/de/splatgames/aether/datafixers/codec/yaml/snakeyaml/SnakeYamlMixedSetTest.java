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
 * Copies sets whose elements share one hash code while Java cannot order them, as SnakeYAML loads them for a
 * {@code !!set}.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps copies of sets with elements of one hash code that Java cannot order")
class SnakeYamlMixedSetTest {

    private static final String REFUSAL =
            "A set has more than 100 elements with the same hash code that Java cannot keep apart quickly";

    /**
     * Makes a set of {@code texts} texts made of "Aa" and "BB", which all have the same hash code, and
     * {@code numbers} whole numbers whose {@code Long.hashCode} is that hash code too.
     */
    @NotNull
    private static Set<Object> colliding(final int texts, final int numbers) {
        final int bits = 16;
        final Set<Object> set = new LinkedHashSet<>();
        for (int i = 0; i < Math.max(texts, numbers); i++) {
            final StringBuilder text = new StringBuilder();
            for (int bit = 0; bit < bits; bit++) {
                text.append((i >> bit & 1) == 0 ? "Aa" : "BB");
            }
            if (i < texts) {
                set.add(text.toString());
            }
            if (i < numbers) {
                final long high = 0x10000000L + i;
                set.add(high << 32 | ((2_067_858_432 ^ (int) high) & 0xFFFFFFFFL));
            }
        }
        return set;
    }

    @Test
    @DisplayName("the elements of the helper have one hash code")
    void helperElementsCollide() {
        assertThat(colliding(3, 3)).extracting(Object::hashCode).containsOnly(2_067_858_432);
    }

    @Test
    @DisplayName("wrap copies a set with 100 elements of two types and one hash code")
    void atTheLimit() {
        final Object wrapped = SnakeYamlOps.wrap(Map.of("s", colliding(50, 50)));

        assertThat(SnakeYamlOps.MAX_MIXED_SET_ELEMENTS).isEqualTo(100);
        assertThat((Set<?>) ((Map<?, ?>) wrapped).get("s")).hasSize(100);
    }

    @Test
    @DisplayName("wrap, unwrap and set refuse a set with 101 elements of two types and one hash code")
    void beyondTheLimit() {
        final Map<String, Object> data = Map.of("s", colliding(51, 50));

        assertThatThrownBy(() -> SnakeYamlOps.wrap(data)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(REFUSAL);
        assertThatThrownBy(() -> SnakeYamlOps.unwrap(data)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(REFUSAL);
        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", data))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(REFUSAL);
    }

    @Test
    @DisplayName("wrap refuses a set with 101 lists of one hash code, which Java cannot order, and copies 100")
    void listsWithoutOrder() {
        final Set<Object> atTheLimit = new LinkedHashSet<>();
        final Set<Object> beyond = new LinkedHashSet<>();
        for (final Object text : colliding(101, 0)) {
            if (atTheLimit.size() < 100) {
                atTheLimit.add(List.of(text));
            }
            beyond.add(List.of(text));
        }

        assertThat((Set<?>) SnakeYamlOps.wrap(atTheLimit)).hasSize(100);
        assertThatThrownBy(() -> SnakeYamlOps.wrap(beyond)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(REFUSAL);
    }

    @Test
    @DisplayName("wrap copies a set of many texts with one hash code, and of many numbers with their own")
    void oneTypeIsCopied() {
        final Set<Object> numbers = new LinkedHashSet<>(List.of(1, 2L, 3.0));
        numbers.addAll(colliding(0, 2_000));

        final Object texts = SnakeYamlOps.wrap(colliding(5_000, 0));
        final Object mixed = SnakeYamlOps.wrap(numbers);

        assertThat((Set<?>) texts).hasSize(5_000);
        assertThat((Set<?>) mixed).hasSize(2_003);
    }
}
