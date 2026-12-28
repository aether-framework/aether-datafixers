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


package de.splatgames.aether.datafixers.codec;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Converts data of SnakeYAML that was not passed through {@link SnakeYamlOps#wrap(Object)}, and that therefore holds
 * the same list or map in several places, into every format.
 */
@DisplayName("Conversions of lists and maps that occur more than once")
class ConversionSharedValuesTest {

    private static final DynamicOps<Object> YAML = Format.SNAKE_YAML.ops();

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("a list that contains itself is an IllegalArgumentException")
    void listThatContainsItself(final Format target) {
        final Object loaded = new Yaml().load("a: &a [*a]");

        assertThatThrownBy(() -> target.ops().convertTo(YAML, loaded))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("A list or map contains itself");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("an alias used twice is converted at both places")
    void aliasUsedTwice(final Format target) {
        final Object loaded = new Yaml().load("base: &base {size: 1}\nfirst: *base\nsecond: *base\n");

        final Dynamic<Object> converted = new Dynamic<>(target.ops(), target.ops().convertTo(YAML, loaded));

        assertThat(converted.get("first").get("size").asInt().result()).contains(1);
        assertThat(converted.get("second").get("size").asInt().result()).contains(1);
    }

    /**
     * Returns YAML with lists {@code a0} to {@code a<levels>}, each holding the one before twice.
     */
    private static Object nestedAliases(final int levels) {
        final StringBuilder text = new StringBuilder("a0: &a0 [1, 1]\n");
        for (int i = 1; i <= levels; i++) {
            text.append("a").append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
        }
        return new Yaml().load(text.toString());
    }

    @org.junit.jupiter.api.Test
    @DisplayName("nested aliases converted into SnakeYAML are converted once each, also far beyond the input")
    void nestedAliasesIntoSnakeYaml() {
        final Dynamic<Object> converted = new Dynamic<>(YAML, YAML.convertTo(YAML, nestedAliases(24)));
        final List<Object> top = converted.get("a24").asListStream().result().orElseThrow().map(Dynamic::value)
                .toList();
        assertThat(top).hasSize(2);
        assertThat(top.get(0)).isSameAs(top.get(1));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("nested aliases converted into a tree of Gson or Jackson are refused once they repeat too much")
    void nestedAliasesIntoTrees(final Format target) {
        final Object loaded = nestedAliases(24);

        assertThatThrownBy(() -> target.ops().convertTo(YAML, loaded))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("the limit is");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("empty lists and maps in many places count against the limit")
    void emptyContainersCount(final Format target) {
        final List<Object> empty = new ArrayList<>();
        final List<Object> list = new ArrayList<>();
        for (int i = 0; i < SnakeYamlOps.MAX_REPEATED_VALUES; i++) {
            list.add(empty);
        }

        assertThatThrownBy(() -> target.ops().convertTo(YAML, list))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("would make " + (SnakeYamlOps.MAX_REPEATED_VALUES + 1) + " values");
    }


    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a tree converted from aliases shares no node, and its places can be changed one by one")
    void treesFromAliasesShareNoNode(final Format target) {
        final Object loaded = nestedAliases(8);
        final DynamicOps<Object> ops = target.ops();

        final Object converted = ops.convertTo(YAML, loaded);

        final java.util.Set<Object> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        final java.util.Deque<Object> todo = new java.util.ArrayDeque<>(List.of(converted));
        int containers = 0;
        while (!todo.isEmpty()) {
            final Object value = todo.pop();
            if (ops.getList(value).isSuccess()) {
                assertThat(seen.add(value)).as("a node in two places").isTrue();
                containers++;
                ops.getList(value).result().orElseThrow().forEach(todo::push);
            } else if (ops.getMapEntries(value).isSuccess()) {
                assertThat(seen.add(value)).as("a node in two places").isTrue();
                containers++;
                ops.getMapEntries(value).result().orElseThrow().forEach(pair -> todo.push(pair.second()));
            }
        }
        // a0 to a8 as written in full: 2^(k+1) - 1 lists for a_k, plus the root
        int expected = 1;
        for (int k = 0; k <= 8; k++) {
            expected += (1 << (k + 1)) - 1;
        }
        assertThat(containers).isEqualTo(expected);
    }

    /**
     * Returns a tree built in Java whose {@code entries} all hold one default map of {@code fields} fields.
     */
    private static Map<String, Object> sharedDefault(final int entries, final int fields) {
        final Map<String, Object> pos = new LinkedHashMap<>();
        for (int i = 0; i < fields; i++) {
            pos.put("f" + i, i);
        }
        final List<Object> list = new ArrayList<>();
        for (int i = 0; i < entries; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", i);
            entry.put("pos", pos);
            list.add(entry);
        }
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("entries", list);
        return root;
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a map that a tree built in Java shares in many entries is copied into each entry of a tree")
    void sharedDefaultIntoTrees(final Format target) {
        final Dynamic<Object> converted = new Dynamic<>(target.ops(),
                target.ops().convertTo(YAML, sharedDefault(200_000, 10)));

        final List<Dynamic<Object>> list = converted.get("entries").asListStream().result().orElseThrow().toList();
        assertThat(list).hasSize(200_000);
        assertThat(list.get(199_999).get("pos").value()).isNotSameAs(list.get(199_998).get("pos").value());
        assertThat(list.get(199_999).get("pos").get("f9").asInt().result()).contains(9);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("a list used as a key in many places is converted at each place, and its text is limited")
    void keysAreConvertedAtEachPlace(final Format target) {
        final List<Integer> big = IntStream.range(0, 1_000_000).boxed()
                .collect(Collectors.toCollection(ArrayList::new));
        final Map<Object, Object> map = new LinkedHashMap<>();
        map.put(List.of(big, big, big, big), "x");

        assertThatThrownBy(() -> target.ops().convertTo(YAML, Map.of("a", map)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Keys of maps that are no texts would be written with more than 10000000 characters");
    }
}
