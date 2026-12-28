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

import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the limits of the copies that {@link SnakeYamlOps} makes of plain Java maps and lists: {@code wrap},
 * {@code unwrap}, and the copies inside {@code set} and the merges.
 */
@DisplayName("Limits of the copies of SnakeYamlOps")
class SnakeYamlCopyLimitsTest {

    private static final SnakeYamlOps OPS = SnakeYamlOps.INSTANCE;

    private static final String TOO_DEEP = "Lists and maps are nested deeper than " + SnakeYamlOps.MAX_DEPTH + " levels";

    private static final String CONTAINS_ITSELF = "A list or map contains itself";

    private static final String KEY_TEXT = "The keys of a map that are lists or maps would be written with more "
            + "than 10000000 characters";

    private static final String KEY_TOO_DEEP = "A key of a map holds lists and maps nested deeper than 512 levels";

    /**
     * Counts the lists on the way down to the innermost value, without calling itself.
     */
    private static int depthOf(final Object value) {
        int depth = 0;
        Object current = value;
        while (current instanceof List<?> list) {
            current = list.get(0);
            depth++;
        }
        return depth;
    }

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
        @DisplayName("is copied by set and every merge if it is exactly MAX_DEPTH deep")
        void atTheLimitIsCopied() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH);

            final int depth = SnakeYamlOps.MAX_DEPTH;
            final Object appended = OPS.mergeToList(new ArrayList<>(), deep).result().orElseThrow();
            final Object merged = OPS.mergeToMap(new LinkedHashMap<>(), "key", deep).result().orElseThrow();
            final Object mergedMap = OPS.mergeToMap(new LinkedHashMap<>(), Map.of("key", deep)).result().orElseThrow();
            final Object set = OPS.set(new LinkedHashMap<>(), "key", deep);

            assertThat(depthOf(((List<?>) appended).get(0))).isEqualTo(depth);
            for (final Object map : new Object[]{merged, mergedMap, set}) {
                assertThat(((Map<?, ?>) map).get("key")).isNotSameAs(deep);
                assertThat(depthOf(((Map<?, ?>) map).get("key"))).isEqualTo(depth);
            }
        }

        @Test
        @DisplayName("is refused by set and the merges with an exception or error instead of a StackOverflowError")
        void veryDeep() {
            final Object deep = nestedLists(100_000);

            assertThat(OPS.mergeToList(new ArrayList<>(), deep).error()).contains(TOO_DEEP);
            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "key", deep))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("wrap and unwrap")
    class WrapAndUnwrap {

        @Test
        @DisplayName("follow exactly MAX_DEPTH levels and refuse one more")
        void depth() {
            final Object atTheLimit = nestedLists(SnakeYamlOps.MAX_DEPTH);
            final Object tooDeep = nestedLists(SnakeYamlOps.MAX_DEPTH + 1);

            assertThat(depthOf(SnakeYamlOps.wrap(atTheLimit))).isEqualTo(SnakeYamlOps.MAX_DEPTH);
            assertThat(depthOf(SnakeYamlOps.unwrap(atTheLimit))).isEqualTo(SnakeYamlOps.MAX_DEPTH);
            assertThatThrownBy(() -> SnakeYamlOps.wrap(tooDeep))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(TOO_DEEP);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(tooDeep))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(TOO_DEEP);
        }

        @Test
        @DisplayName("refuse very deep nesting with an exception instead of a StackOverflowError")
        void veryDeep() {
            final Object deep = nestedLists(100_000);

            assertThatThrownBy(() -> SnakeYamlOps.wrap(deep)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(deep)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("still replace null and the null sentinel in nested maps and lists")
        void nulls() {
            final Map<String, Object> data = new LinkedHashMap<>();
            final List<Object> list = new ArrayList<>();
            list.add(null);
            data.put("list", list);
            data.put("value", null);

            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(data);

            assertThat(wrapped.get("value")).isSameAs(SnakeYamlOps.NULL);
            assertThat(((List<?>) wrapped.get("list")).get(0)).isSameAs(SnakeYamlOps.NULL);
            assertThat(SnakeYamlOps.unwrap(wrapped)).isEqualTo(data);
        }
    }

    @Nested
    @DisplayName("Aliases and shared values")
    class Aliases {

        @Test
        @DisplayName("a list that contains itself is an IllegalArgumentException everywhere it is copied")
        void listThatContainsItself() {
            final Object loaded = new Yaml().load("a: &a [*a]");
            final Object self = ((Map<?, ?>) loaded).get("a");

            assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(CONTAINS_ITSELF);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(loaded))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(CONTAINS_ITSELF);
            assertThat(OPS.mergeToList(new ArrayList<>(), self).error()).contains(CONTAINS_ITSELF);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), "a", self).error()).contains(CONTAINS_ITSELF);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), loaded).error()).contains(CONTAINS_ITSELF);
            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "a", self))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(CONTAINS_ITSELF);
        }

        @Test
        @DisplayName("an alias used twice in a small document gives a copy at each place, as in 0.5.0")
        void aliasUsedTwice() {
            final Map<?, ?> loaded = new Yaml().load(
                    "base: &base {size: 1, tags: [a, b]}\nfirst: *base\nsecond: *base\n");
            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(loaded);

            assertThat(wrapped.get("first")).isEqualTo(Map.of("size", 1, "tags", List.of("a", "b")));
            assertThat(wrapped.get("second")).isEqualTo(wrapped.get("first")).isNotSameAs(wrapped.get("first"));
            assertThat(wrapped.get("first")).isNotSameAs(loaded.get("first"));
            final Map<?, ?> unwrapped = (Map<?, ?>) SnakeYamlOps.unwrap(wrapped);
            assertThat(unwrapped).isEqualTo(wrapped);
            assertThat(unwrapped.get("second")).isNotSameAs(unwrapped.get("first")).isNotSameAs(wrapped.get("first"));
        }

        @Test
        @DisplayName("nested aliases are copied once per alias, in time and memory linear in the input")
        void nestedAliases() {
            final StringBuilder text = new StringBuilder("a0: &a0 [1, 1]\n");
            for (int i = 1; i <= 24; i++) {
                text.append("a").append(i).append(": &a").append(i)
                        .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
            }
            final Object loaded = new Yaml().load(text.toString());

            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(loaded);
            final List<?> top = (List<?>) wrapped.get("a24");
            assertThat(top.get(0)).isSameAs(top.get(1)).isSameAs(wrapped.get("a23"));
            assertThat(leaves(wrapped.get("a10"))).isEqualTo(2048);
            final Map<?, ?> set = (Map<?, ?>) OPS.set(new LinkedHashMap<>(), "k", loaded);
            final List<?> setTop = (List<?>) ((Map<?, ?>) set.get("k")).get("a24");
            assertThat(setTop.get(0)).isSameAs(setTop.get(1)).isNotSameAs(top.get(0));
            assertThat(OPS.mergeToList(new ArrayList<>(), loaded).result()).isPresent();
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), loaded).result()).isPresent();
        }

        @Test
        @DisplayName("a list that a tree built in Java shares in many places stays one list in the copy")
        void sharedListOfJava() {
            final List<String> shared = IntStream.range(0, 200).mapToObj(i -> "v" + i).toList();
            final Map<String, Object> root = new LinkedHashMap<>();
            for (int i = 0; i < 100_000; i++) {
                root.put("k" + i, shared);
            }

            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(root);
            assertThat(wrapped.get("k0")).isEqualTo(shared).isNotSameAs(shared);
            assertThat(wrapped.get("k99999")).isSameAs(wrapped.get("k0"));
        }

        @Test
        @DisplayName("a list as the key of a map is kept as an equal list")
        void listAsKey() {
            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(new Yaml().load("m: {? [1, [2, 3]] : x}"));

            assertThat(wrapped.get("m")).isEqualTo(Map.of(List.of(1, List.of(2, 3)), "x"));
        }

        @Test
        @DisplayName("a key that is a number is kept by wrap, set, the merges and unwrap, and becomes a text in JSON")
        void numberAsKey() {
            final Object wrapped = SnakeYamlOps.wrap(new Yaml().load("1: a\nb: c\n"));

            assertThat(wrapped).isEqualTo(Map.of(1, "a", "b", "c"));
            assertThat(OPS.set(wrapped, "d", "e")).isEqualTo(Map.of(1, "a", "b", "c", "d", "e"));
            assertThat(OPS.mergeToMap(wrapped, Map.of("d", "e")).result())
                    .hasValue(Map.of(1, "a", "b", "c", "d", "e"));
            assertThat(SnakeYamlOps.unwrap(wrapped)).isEqualTo(Map.of(1, "a", "b", "c"));
            assertThat(GsonOps.INSTANCE.convertTo(OPS, wrapped).toString()).isEqualTo("{\"1\":\"a\",\"b\":\"c\"}");
        }

        @Test
        @DisplayName("a key of a map is copied at each place, and its text is limited")
        void keysAreCopiedAtEachPlace() {
            final List<Integer> big = IntStream.range(0, 1_000_000).boxed()
                    .collect(Collectors.toCollection(ArrayList::new));
            final Map<Object, Object> map = new LinkedHashMap<>();
            map.put(List.of(big, big, big, big, big, big), "x");
            final Map<Object, Object> small = new LinkedHashMap<>();
            final List<Object> sharedKey = List.of(1, 2);
            small.put(List.of(sharedKey, sharedKey), "x");

            final Map<?, ?> copied = (Map<?, ?>) SnakeYamlOps.wrap(small);
            final List<?> key = (List<?>) copied.keySet().iterator().next();
            assertThat(key).isEqualTo(List.of(List.of(1, 2), List.of(1, 2)));
            assertThat(key.get(0)).isNotSameAs(key.get(1));
            assertThatThrownBy(() -> SnakeYamlOps.wrap(map)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(KEY_TEXT);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(map)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "a", map))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), Map.of("a", map)).error()).contains(KEY_TEXT);
        }

        @Test
        @DisplayName("mergeToMap copies keys of the second map that are lists")
        void mergeCopiesKeys() {
            final List<Object> key = new ArrayList<>(List.of(1, 2));
            final Map<Object, Object> other = new LinkedHashMap<>();
            other.put(key, "x");

            final Map<?, ?> merged = (Map<?, ?>) OPS.mergeToMap(new LinkedHashMap<>(), other).result().orElseThrow();
            final Object copiedKey = merged.keySet().iterator().next();
            assertThat(copiedKey).isEqualTo(key).isNotSameAs(key);
        }

        @Test
        @DisplayName("a key of a map that contains itself is an IllegalArgumentException about the depth of keys")
        void keyThatContainsItself() {
            final List<Object> outer = new ArrayList<>();
            final List<Object> inner = new ArrayList<>();
            outer.add(inner);
            inner.add(outer);
            final Map<Object, Object> map = new IdentityHashMap<>(); // The hash code of the key would not end
            map.put(outer, "x");

            assertThatThrownBy(() -> SnakeYamlOps.wrap(map))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(KEY_TOO_DEEP);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), Map.of("a", map)).error()).contains(KEY_TOO_DEEP);
        }

        /**
         * Counts the values in nested lists that are no list.
         */
        private int leaves(final Object value) {
            if (value instanceof List<?> list) {
                return list.stream().mapToInt(this::leaves).sum();
            }
            return 1;
        }
    }
}
