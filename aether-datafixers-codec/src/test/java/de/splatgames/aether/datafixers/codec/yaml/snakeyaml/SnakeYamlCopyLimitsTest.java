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
    @DisplayName("A value that would make the result deeper than MAX_DEPTH")
    class TooDeep {

        @Test
        @DisplayName("is an error result of mergeToList and of both mergeToMap methods")
        void mergeReportsAnError() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH);

            assertThat(OPS.mergeToList(new ArrayList<>(), deep).error()).contains(TOO_DEEP);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), "key", deep).error()).contains(TOO_DEEP);
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), Map.of("key", deep)).error()).contains(TOO_DEEP);
        }

        @Test
        @DisplayName("is an IllegalArgumentException of set, as documented")
        void setThrowsTheDocumentedException() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH);

            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "key", deep))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(TOO_DEEP);
        }

        @Test
        @DisplayName("is put in by all merges and by set if the result is exactly MAX_DEPTH deep, and converts")
        void atTheLimitIsCopied() {
            final Object deep = nestedLists(SnakeYamlOps.MAX_DEPTH - 1);

            final Object list = OPS.mergeToList(new ArrayList<>(), deep).result().orElseThrow();
            final Object map = OPS.mergeToMap(new LinkedHashMap<>(), "key", deep).result().orElseThrow();

            assertThat(list).isEqualTo(List.of(deep));
            assertThat(map).isEqualTo(Map.of("key", deep));
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), Map.of("key", deep)).result()).contains(map);
            assertThat(OPS.set(new LinkedHashMap<>(), "key", deep)).isEqualTo(map);
            assertThat(GsonOps.INSTANCE.convertTo(OPS, list).isJsonArray()).isTrue();
            assertThat(GsonOps.INSTANCE.convertTo(OPS, map).isJsonObject()).isTrue();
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

            assertThat(SnakeYamlOps.wrap(atTheLimit)).isEqualTo(atTheLimit);
            assertThat(SnakeYamlOps.unwrap(atTheLimit)).isEqualTo(atTheLimit);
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
    }

    @Nested
    @DisplayName("Aliases")
    class Aliases {

        @Test
        @DisplayName("a list that contains itself is an IllegalArgumentException everywhere it is copied")
        void listThatContainsItself() {
            final Object loaded = new Yaml().load("a: &a [*a]");
            final Object self = ((Map<?, ?>) loaded).get("a");
            final String message = "A list, map or set contains itself";

            assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(loaded))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
            assertThatThrownBy(() -> OPS.convertTo(OPS, loaded))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
            assertThat(OPS.mergeToList(new ArrayList<>(), self).error()).contains(message);
            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "a", self))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
            assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(OPS, loaded))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("a normal alias used twice gives both values, as copies of their own")
        void aliasUsedTwice() {
            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(new Yaml().load(
                    "base: &base {size: 1, tags: [a, b]}\nfirst: *base\nsecond: *base\n"));

            assertThat(wrapped.get("first")).isEqualTo(Map.of("size", 1, "tags", List.of("a", "b")));
            assertThat(wrapped.get("second")).isEqualTo(wrapped.get("first")).isNotSameAs(wrapped.get("first"));
            assertThat(SnakeYamlOps.unwrap(wrapped)).isEqualTo(wrapped);
        }

        @Test
        @DisplayName("nested aliases are copied while they repeat at most MAX_REPEATED_VALUES values")
        void nestedAliasesBelowTheLimit() {
            final StringBuilder text = new StringBuilder("a0: &a0 [1, 1]\n");
            for (int i = 1; i <= 10; i++) {
                text.append("a").append(i).append(": &a").append(i)
                        .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
            }
            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(new Yaml().load(text.toString()));

            assertThat(leaves(wrapped.get("a10"))).isEqualTo(2048);
        }

        @Test
        @DisplayName("a list used twice repeats its values, and one value more than MAX_REPEATED_VALUES is refused")
        void repeatedValuesLimit() {
            final List<Integer> atTheLimit = IntStream.range(0, SnakeYamlOps.MAX_REPEATED_VALUES).boxed()
                    .collect(Collectors.toCollection(ArrayList::new));
            final List<Integer> aboveTheLimit = new ArrayList<>(atTheLimit);
            aboveTheLimit.add(0);

            assertThat(((List<?>) SnakeYamlOps.wrap(List.of(atTheLimit, atTheLimit))).get(1)).isEqualTo(atTheLimit);
            assertThatThrownBy(() -> SnakeYamlOps.wrap(List.of(aboveTheLimit, aboveTheLimit)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Lists, maps or sets that occur more than once repeat more than "
                            + SnakeYamlOps.MAX_REPEATED_VALUES + " values");
            assertThat(OPS.mergeToList(new ArrayList<>(), List.of(aboveTheLimit, aboveTheLimit)).error())
                    .contains("Lists, maps or sets that occur more than once repeat more than "
                            + SnakeYamlOps.MAX_REPEATED_VALUES + " values");
        }

        @Test
        @DisplayName("a list that a tree of Java shares in many places is refused with a message that names no YAML")
        void sharedListOfJava() {
            final List<String> shared = IntStream.range(0, 200).mapToObj(i -> "v" + i).toList();
            final Map<String, Object> root = new LinkedHashMap<>();
            for (int i = 0; i < 1000; i++) {
                root.put("k" + i, shared);
            }

            assertThatThrownBy(() -> SnakeYamlOps.wrap(root)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Lists, maps or sets that occur more than once repeat more than "
                            + SnakeYamlOps.MAX_REPEATED_VALUES + " values");
        }

        @Test
        @DisplayName("a list as the key of a map becomes its text")
        void listAsKey() {
            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(new Yaml().load("m: {? [1, [2, 3]] : x}"));

            assertThat(wrapped.get("m")).isEqualTo(Map.of("[1, [2, 3]]", "x"));
        }

        @Test
        @DisplayName("a binary value or date in a list or map key is written as the text it has as a key of its own")
        void binaryAndDateInAKey() {
            final Object loaded = new Yaml().load("""
                    ? [!!binary QUJD, 2001-12-14t21:59:43.10-05:00]
                    : x
                    ? {!!binary QUJD: 2001-12-14}
                    : y
                    """);

            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(loaded);

            assertThat(new ArrayList<Object>(wrapped.keySet()))
                    .containsExactly("[QUJD, 2001-12-15T02:59:43.100Z]", "{QUJD=2001-12-14}");
            assertThat(GsonOps.INSTANCE.convertTo(OPS, loaded).toString())
                    .isEqualTo("{\"[QUJD, 2001-12-15T02:59:43.100Z]\":\"x\",\"{QUJD=2001-12-14}\":\"y\"}");
        }

        @Test
        @DisplayName("a key of a map counts towards MAX_REPEATED_VALUES like a value")
        void repeatedValuesInAKey() {
            final List<Integer> aboveTheLimit = IntStream.rangeClosed(0, SnakeYamlOps.MAX_REPEATED_VALUES).boxed()
                    .collect(Collectors.toCollection(ArrayList::new));
            final Map<Object, Object> map = new LinkedHashMap<>();
            map.put(List.of(aboveTheLimit, aboveTheLimit), "x");

            assertThatThrownBy(() -> SnakeYamlOps.wrap(map)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(map)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> OPS.set(new LinkedHashMap<>(), "a", map))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(OPS.mergeToMap(map, new LinkedHashMap<>()).error()).isPresent();
            assertThat(OPS.mergeToMap(new LinkedHashMap<>(), map).error()).isPresent();
        }

        @Test
        @DisplayName("a key of a map that contains itself is an IllegalArgumentException")
        void keyThatContainsItself() {
            final List<Object> outer = new ArrayList<>();
            final List<Object> inner = new ArrayList<>();
            outer.add(inner);
            inner.add(outer);
            final Map<Object, Object> map = new IdentityHashMap<>(); // The hash code of the key would not end
            map.put(outer, "x");

            assertThatThrownBy(() -> SnakeYamlOps.wrap(map))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("A list, map or set contains itself");
            assertThat(OPS.mergeToMap(map, new LinkedHashMap<>()).error()).isPresent();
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
