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

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the copies of {@link SnakeYamlOps}, which copy each list or map once, never share a list or map with
 * their input: every list and map of the result is changed, and the input must stay as it was.
 */
@DisplayName("Copies of SnakeYamlOps share nothing with their input")
class SnakeYamlCopiesShareNothingTest {

    private static final DynamicOps<Object> OPS = SnakeYamlOps.INSTANCE;

    /**
     * Returns YAML with aliases of maps and lists, nested aliases and a list that occurs in a key.
     */
    private static Object input() {
        return new Yaml().load("""
                base: &base {size: 1, tags: &tags [a, b]}
                first: *base
                second: *base
                tags: *tags
                nested: &n [*base, *tags, [*base]]
                more: [*n, *n]
                keyed: {? [1, 2] : x}
                """);
    }

    static Stream<Arguments> copies() {
        return Stream.of(
                Arguments.of("wrap", (UnaryOperator<Object>) SnakeYamlOps::wrap),
                Arguments.of("unwrap", (UnaryOperator<Object>) SnakeYamlOps::unwrap),
                Arguments.of("set", (UnaryOperator<Object>) in -> OPS.set(new LinkedHashMap<>(), "k", in)),
                Arguments.of("mergeToMap with a key", (UnaryOperator<Object>) in ->
                        result(OPS.mergeToMap(new LinkedHashMap<>(), OPS.createString("k"), in))),
                Arguments.of("mergeToMap of maps", (UnaryOperator<Object>) in ->
                        result(OPS.mergeToMap(new LinkedHashMap<>(), in))),
                Arguments.of("mergeToList", (UnaryOperator<Object>) in ->
                        result(OPS.mergeToList(new ArrayList<>(), in))),
                Arguments.of("convertTo", (UnaryOperator<Object>) in -> OPS.convertTo(OPS, in)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("copies")
    @DisplayName("changing every list and map of the result leaves the input as it was")
    void resultSharesNothing(final String name, final UnaryOperator<Object> copy) {
        final Object input = input();
        final String before = String.valueOf(input);
        final Set<Object> inputContainers = containers(input);

        final Object result = copy.apply(input);

        final Set<Object> resultContainers = containers(result);
        assertThat(resultContainers).noneMatch(inputContainers::contains);
        for (final Object container : resultContainers) {
            mutate(container);
        }
        assertThat(String.valueOf(input)).isEqualTo(before);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("copies")
    @DisplayName("a map that occurs in several places of a small input is copied for each place, as in 0.5.0")
    @SuppressWarnings("unchecked")
    void smallInputIsCopiedAtEachPlace(final String name, final UnaryOperator<Object> copy) {
        final Object input = input();

        final Object result = copy.apply(input);

        final Map<String, Object> root = (Map<String, Object>) find(result);
        assertThat(root.get("first")).isNotSameAs(root.get("second")).isEqualTo(root.get("second"))
                .isEqualTo(Map.of("size", 1, "tags", List.of("a", "b")));
        assertThat(((List<Object>) root.get("more")).get(0)).isNotSameAs(((List<Object>) root.get("more")).get(1));
        assertThat(new Yaml().dump(SnakeYamlOps.unwrap(result))).doesNotContain("&id").doesNotContain("*id");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("copies")
    @DisplayName("a map that nested aliases put in very many places stays one map in the result")
    @SuppressWarnings("unchecked")
    void sharingIsKeptForNestedAliases(final String name, final UnaryOperator<Object> copy) {
        final StringBuilder yaml = new StringBuilder("a0: &a0 {size: 1}\n");
        for (int i = 1; i <= 30; i++) {
            yaml.append('a').append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a")
                    .append(i - 1).append("]\n");
        }
        final org.yaml.snakeyaml.LoaderOptions options = new org.yaml.snakeyaml.LoaderOptions();
        options.setMaxAliasesForCollections(1_000);
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("doc", new Yaml(options).load(yaml.toString()));

        final Object result = copy.apply(root);

        final java.util.Deque<Object> todo = new java.util.ArrayDeque<>(List.of(result));
        List<Object> top = null;
        while (top == null && !todo.isEmpty()) {
            final Object next = todo.pop();
            if (next instanceof Map<?, ?> map) {
                if (map.containsKey("a30")) {
                    top = (List<Object>) map.get("a30");
                } else {
                    todo.addAll(map.values());
                }
            } else if (next instanceof List<?> list) {
                todo.addAll(list);
            }
        }
        assertThat(top).isNotNull();
        assertThat(top.get(0)).isSameAs(top.get(1));
    }

    /**
     * Returns the copied root map inside the result of one of the operations.
     */
    @SuppressWarnings("unchecked")
    private static Object find(final Object result) {
        if (result instanceof Map<?, ?> map && map.containsKey("k")) {
            return map.get("k");
        }
        if (result instanceof List<?> list) {
            return list.get(0);
        }
        return result;
    }

    private static Object result(final DataResult<Object> result) {
        return result.result().orElseThrow();
    }

    /**
     * Collects the lists and maps of a tree by identity, keys included.
     */
    private static Set<Object> containers(final Object root) {
        final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        final List<Object> todo = new ArrayList<>(List.of(root));
        while (!todo.isEmpty()) {
            final Object value = todo.remove(todo.size() - 1);
            if (value instanceof Map<?, ?> map && seen.add(value)) {
                todo.addAll(map.keySet());
                todo.addAll(map.values());
            } else if (value instanceof List<?> list && seen.add(value)) {
                todo.addAll(list);
            }
        }
        return seen;
    }

    @SuppressWarnings("unchecked")
    private static void mutate(final Object container) {
        if (container instanceof Map<?, ?> map) {
            ((Map<Object, Object>) map).put("changed", 1);
        } else {
            ((List<Object>) container).add("changed");
        }
    }
}
