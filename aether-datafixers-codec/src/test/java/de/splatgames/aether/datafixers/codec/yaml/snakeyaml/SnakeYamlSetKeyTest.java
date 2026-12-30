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

import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that a key of a map that is a set, which SnakeYAML makes of a {@code !!set}, counts against
 * {@link Conversions#MAX_KEY_TEXT} like a key that is a list or map, in {@link SnakeYamlOps#createMap(Stream)} and in
 * the copies of {@link SnakeYamlOps#wrap(Object)}.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("SnakeYamlOps with keys that are sets")
class SnakeYamlSetKeyTest {

    private static final String MESSAGE = "The keys of a map that are lists or maps would be written with more than "
            + Conversions.MAX_KEY_TEXT + " characters";

    /**
     * Returns 490 bytes of YAML with 43 aliases, below the 50 that SnakeYAML allows by default: 22 lists, each
     * holding the one before twice, and a map whose key is a set of the last list. Written as text, the key has
     * 20,971,518 characters.
     */
    @NotNull
    private static String doubledListInSetKey() {
        final StringBuilder yaml = new StringBuilder("l1: &l1 [a, a]\n");
        for (int i = 2; i <= 22; i++) {
            yaml.append('l').append(i).append(": &l").append(i).append(" [*l").append(i - 1).append(", *l")
                    .append(i - 1).append("]\n");
        }
        return yaml.append("m: {? !!set {? *l22} : v}\n").toString();
    }

    @NotNull
    private static Map<?, ?> load(@NotNull final String yaml) {
        return new Yaml().load(yaml);
    }

    @NotNull
    private static Object keyOf(@NotNull final Object key) {
        final Map<?, ?> map = (Map<?, ?>) SnakeYamlOps.INSTANCE.createMap(Stream.of(Pair.of(key, "v")));
        return map.keySet().iterator().next();
    }

    @Test
    @DisplayName("createMap refuses a set key of a document that would be written with too many characters")
    void createMapRefusesSetKey() {
        final Object map = load(doubledListInSetKey()).get("m");
        final SnakeYamlOps ops = SnakeYamlOps.INSTANCE;

        assertThatThrownBy(() -> ops.createMap(ops.getMapEntries(map).result().orElseThrow()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
    }

    @Test
    @DisplayName("wrap refuses a set key of a document that would be written with too many characters")
    void wrapRefusesSetKey() {
        final Map<?, ?> loaded = load(doubledListInSetKey());

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
    }

    @Test
    @DisplayName("counts set keys together with list keys in one call of createMap")
    void setKeysAddUp() {
        final String text = "x".repeat(Conversions.MAX_KEY_TEXT / 2);
        final Stream<Pair<Object, Object>> entries = Stream.of(Pair.of(Set.of(text), 1),
                Pair.of(new ArrayList<>(List.of(text)), 2));

        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.createMap(entries))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
    }

    @Test
    @DisplayName("writes sets in keys as toString does")
    void sameAsToString() {
        final Set<Object> set = new LinkedHashSet<>(List.of("a", List.of(1, 2), Map.of("k", "v")));
        final Map<Object, Object> inner = new LinkedHashMap<>();
        inner.put(new LinkedHashSet<>(List.of("s")), List.of(new LinkedHashSet<>(List.of(3))));
        final List<Object> list = new ArrayList<>(List.of(set, inner, Set.of()));

        assertThat(keyOf(set)).isEqualTo(set.toString());
        assertThat(keyOf(list)).isEqualTo(list.toString());
    }

    @Test
    @DisplayName("wrap copies a set key and a set value, with their elements as they are")
    void wrapCopiesSets() {
        final Map<?, ?> loaded = load("{? !!set {? [a, 1], b} : x, s: !!set {~, c}}\n");

        final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(loaded);

        assertThat(wrapped).isEqualTo(loaded);
        final Object key = wrapped.keySet().iterator().next();
        assertThat(key).isInstanceOf(Set.class).isNotSameAs(loaded.keySet().iterator().next());
        assertThat(wrapped.get("s")).isInstanceOf(Set.class).isNotSameAs(loaded.get("s"));
        assertThat(new ArrayList<Object>((Set<?>) wrapped.get("s"))).containsExactly(null, "c");
    }
}
