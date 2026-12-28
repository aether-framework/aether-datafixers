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

import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks data of SnakeYAML in which one list or map occurs in many places, as a fix makes it when it puts one default
 * map into every entry: the copies of {@link SnakeYamlOps} copy such a list or map once and put the copy into all its
 * places, and they never share a list or map with their input.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Lists and maps in many places of SnakeYAML data")
class SharedCollectionsTest {

    private static final SnakeYamlOps OPS = SnakeYamlOps.INSTANCE;

    private static final int ENTRIES = 200_000;

    private static final List<DynamicOps<?>> TREES = List.of(GsonOps.INSTANCE, JacksonJsonOps.INSTANCE,
            JacksonYamlOps.INSTANCE, JacksonTomlOps.INSTANCE, JacksonXmlOps.INSTANCE);

    /**
     * The ways in which the default map comes into the entries.
     */
    enum Pattern {
        /** A fix builds each entry anew with {@code createMap}, with the default as one of its values. */
        CREATE_MAP,
        /** A fix replaces each entry with the default. */
        REPLACE,
        /** The input was built in Java, and each entry holds the same default map. */
        JAVA
    }

    static Stream<Arguments> patterns() {
        return Stream.of(Pattern.values())
                .flatMap(pattern -> Stream.of(1, 2, 10).map(fields -> Arguments.of(pattern, fields)));
    }

    private static Map<String, Object> defaults(final int fields) {
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < fields; i++) {
            map.put("f" + i, i);
        }
        return map;
    }

    private static Object input(final Pattern pattern, final int fields) {
        final Map<String, Object> shared = defaults(fields);
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", i);
            if (pattern == Pattern.JAVA) {
                entry.put("pos", shared);
            }
            entries.add(entry);
        }
        final Map<String, Object> root = new LinkedHashMap<>();
        root.put("entries", entries);
        return root;
    }

    private static Object posOf(final Pattern pattern, final Object entry) {
        return pattern == Pattern.REPLACE ? entry : ((Map<?, ?>) entry).get("pos");
    }

    @ParameterizedTest(name = "{0}, {1} fields")
    @MethodSource("patterns")
    @DisplayName("a default map in every entry passes the steps of a fix and every conversion")
    void defaultInEveryEntry(final Pattern pattern, final int fields) {
        final Dynamic<Object> input = new Dynamic<>(OPS, input(pattern, fields));
        final Dynamic<Object> pos = new Dynamic<>(OPS, OPS.createMap(defaults(fields).entrySet().stream()
                .map(e -> Pair.of(OPS.createString(e.getKey()),
                        e.getValue()))));
        final UnaryOperator<Dynamic<Object>> perEntry = switch (pattern) {
            case CREATE_MAP -> e -> new Dynamic<>(OPS, OPS.createMap(Stream.of(
                    Pair.of(OPS.createString("id"), e.get("id").value()),
                    Pair.of(OPS.createString("pos"), pos.value()))));
            case REPLACE -> e -> pos;
            case JAVA -> e -> e;
        };

        final Dynamic<Object> updated = input.update("entries", list -> list.createList(
                list.asListStream().getOrThrow(IllegalStateException::new).map(perEntry)));
        final Dynamic<Object> result = updated.set("format", updated.createString("v3"));

        final List<?> entries = (List<?>) OPS.get(result.value(), "entries");
        assertThat(entries).hasSize(ENTRIES);
        final Object first = posOf(pattern, entries.get(0));
        assertThat(first).isEqualTo(defaults(fields));
        assertThat(entries).allSatisfy(entry -> assertThat(posOf(pattern, entry)).isSameAs(first));
        for (final Function<Object, Object> copy : List.<Function<Object, Object>>of(SnakeYamlOps::wrap,
                SnakeYamlOps::unwrap)) {
            final List<?> copied = (List<?>) ((Map<?, ?>) copy.apply(result.value())).get("entries");
            assertThat(posOf(pattern, copied.get(ENTRIES - 1))).isSameAs(posOf(pattern, copied.get(0)))
                    .isNotSameAs(first);
        }
        // Entries that are nothing but the default map of 10 fields copy about 2,000,000 values again, more than
        // MAX_REPEATED_VALUES and more than MAX_REPEAT_FACTOR times the about 200,000 values that occur once
        final boolean refused = pattern == Pattern.REPLACE
                && (long) (ENTRIES - 1) * fields > Math.max(SnakeYamlOps.MAX_REPEATED_VALUES,
                (long) SnakeYamlOps.MAX_REPEAT_FACTOR * (ENTRIES + fields + 1));
        for (final DynamicOps<?> target : TREES) {
            if (refused) {
                assertThatThrownBy(() -> result.convert(target)).as("conversion into %s", target)
                        .isInstanceOf(IllegalArgumentException.class)
                        .hasMessage("Lists, maps or sets that occur more than once would make more than "
                                + SnakeYamlOps.MAX_REPEATED_VALUES + " values again");
                continue;
            }
            final Dynamic<?> converted = result.convert(target);
            assertThat(converted.get("entries").asListStream().getOrThrow(IllegalStateException::new).count())
                    .as("entries in %s", target).isEqualTo(ENTRIES);
        }
    }

    @Test
    @DisplayName("the copies share no list or map with their input, and a change to a copy leaves the input as it was")
    void copiesAreSeparate() {
        final Object loaded = new Yaml().load("base: &base {size: 1, tags: [a, b]}\nfirst: *base\nsecond: [*base]\n");
        final Map<String, Object> input = new LinkedHashMap<>();
        input.put("yaml", loaded);
        input.put("java", input(Pattern.JAVA, 2));
        final Set<Object> inputCollections = collections(input);

        final List<Object> copies = List.of(
                SnakeYamlOps.wrap(input),
                Objects.requireNonNull(SnakeYamlOps.unwrap(input)),
                OPS.convertTo(OPS, input),
                Objects.requireNonNull(OPS.get(OPS.set(new LinkedHashMap<>(), "k", input), "k")),
                OPS.mergeToMap(new LinkedHashMap<>(), input).result().orElseThrow(),
                ((List<?>) OPS.mergeToList(new ArrayList<>(), input).result().orElseThrow()).get(0),
                OPS.mergeToMap(new LinkedHashMap<>(), OPS.createString("k"), input).result()
                        .map(map -> ((Map<?, ?>) map).get("k")).orElseThrow());

        for (final Object copy : copies) {
            assertThat(Collections.disjoint(collections(copy), inputCollections)).isTrue();
            @SuppressWarnings("unchecked")
            final Map<String, Object> base = (Map<String, Object>) ((Map<?, ?>) ((Map<?, ?>) copy).get("yaml")).get("base");
            base.put("size", 2);
            assertThat(((Map<?, ?>) ((Map<?, ?>) copy).get("yaml")).get("first")).isSameAs(base);
            assertThat(((Map<?, ?>) loaded).get("base")).isEqualTo(Map.of("size", 1, "tags", List.of("a", "b")));
        }
    }

    /**
     * Returns the lists, maps and sets of a tree by identity.
     */
    private static Set<Object> collections(final Object root) {
        final Set<Object> found = Collections.newSetFromMap(new IdentityHashMap<>());
        final Deque<Object> next = new ArrayDeque<>(List.of(root));
        while (!next.isEmpty()) {
            final Object value = next.pop();
            if (value instanceof Map<?, ?> map && found.add(map)) {
                next.addAll(map.values());
            } else if (value instanceof Collection<?> collection && found.add(collection)) {
                next.addAll(collection);
            }
        }
        return found;
    }

    /**
     * Returns YAML whose lists refer to the list before them twice, for the given number of levels.
     */
    private static String nestedAliases(final int levels) {
        final StringBuilder yaml = new StringBuilder("a0: &a0 [1, 2]\n");
        for (int i = 1; i <= levels; i++) {
            yaml.append("a").append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
        }
        return yaml.toString();
    }

    @Test
    @Timeout(30)
    @DisplayName("lists behind 24 levels of aliases stay one object each after wrap, and Gson and Jackson refuse them")
    void nestedAliasesThroughEveryFormat() {
        final Object wrapped = SnakeYamlOps.wrap(new Yaml().load(nestedAliases(24)));

        final List<?> top = (List<?>) ((Map<?, ?>) wrapped).get("a24");
        assertThat(top.get(0)).isSameAs(top.get(1));
        assertThat(collections(OPS.convertTo(OPS, wrapped))).hasSize(26);
        assertThat(collections(OPS.set(new LinkedHashMap<>(), "k", wrapped))).hasSize(27);
        for (final DynamicOps<?> target : TREES) {
            assertThatThrownBy(() -> target.convertTo(OPS, wrapped)).as("into %s", target)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("Lists, maps or sets that occur more than once would make more than");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("trees")
    @DisplayName("a tree of Gson or Jackson made from lists behind aliases holds each node once, so its copies stay small")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void treesFromAliasesShareNoNode(final DynamicOps target) {
        final Object wrapped = SnakeYamlOps.wrap(new Yaml().load(nestedAliases(10)));

        final Object converted = target.convertTo(OPS, wrapped);
        final Object copied = target.convertTo(target, converted);
        final Object set = target.set(target.emptyMap(), "k", converted);
        final Object merged = target.mergeToMap(target.emptyMap(), converted).result().orElseThrow();
        final Object back = OPS.convertTo(target, converted);

        // a10 holds 2 to the 10 lists of two numbers, and a0 to a9 the smaller ones once more
        final int nodes = nodes(converted);
        assertThat(nodes).isEqualTo(distinctNodes(converted)).isLessThan(10_000);
        assertThat(nodes(copied)).isEqualTo(nodes);
        assertThat(nodes(set)).isEqualTo(nodes + 1);
        assertThat(nodes(merged)).isEqualTo(nodes);
        assertThat(((Map<?, ?>) back).get("a10")).isEqualTo(((Map<?, ?>) wrapped).get("a10"));
    }

    static Stream<DynamicOps<?>> trees() {
        return TREES.stream();
    }

    /**
     * Counts the objects and arrays of a Gson or Jackson tree once per place.
     */
    private static int nodes(final Object root) {
        int count = 0;
        final Deque<Object> next = new ArrayDeque<>(List.of(root));
        while (!next.isEmpty()) {
            final Object node = next.pop();
            if (node instanceof JsonObject object) {
                count++;
                object.entrySet().forEach(entry -> next.push(entry.getValue()));
            } else if (node instanceof JsonArray array) {
                count++;
                array.forEach(next::push);
            } else if (node instanceof JsonNode json && json.isContainerNode()) {
                count++;
                json.forEach(next::push);
            }
        }
        return count;
    }

    /**
     * Counts the distinct objects and arrays of a Gson or Jackson tree, told apart by identity.
     */
    private static int distinctNodes(final Object root) {
        final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        final Deque<Object> next = new ArrayDeque<>(List.of(root));
        while (!next.isEmpty()) {
            final Object node = next.pop();
            if (node instanceof JsonObject object && seen.add(object)) {
                object.entrySet().forEach(entry -> next.push(entry.getValue()));
            } else if (node instanceof JsonArray array && seen.add(array)) {
                array.forEach(next::push);
            } else if (node instanceof JsonNode json && json.isContainerNode()
                    && seen.add(json)) {
                json.forEach(next::push);
            }
        }
        return seen.size();
    }
}
