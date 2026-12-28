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
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Copies YAML whose aliases stand for far more values than its text has. The build runs this class with a small
 * heap, in which the copy must end with an exception.
 */
@DisplayName("SnakeYamlOps with nested aliases in a small heap")
class SnakeYamlAliasSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    private static final int LEVELS = 24;

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    /**
     * Returns YAML in which each level of aliases refers twice to the level before.
     */
    static String nestedAliases() {
        final StringBuilder text = new StringBuilder("a0: &a0 [1,1]\n");
        for (int i = 1; i <= LEVELS; i++) {
            text.append("a").append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]\n");
        }
        return text.toString();
    }

    @Test
    @DisplayName("nested aliases stay small in wrap, unwrap, set and the merges, as each list is copied once")
    @SuppressWarnings("unchecked")
    void nestedAliasesStaySmall() {
        final Object loaded = new Yaml().load(nestedAliases());

        final List<Object> copies = new ArrayList<>();
        copies.add(SnakeYamlOps.wrap(loaded));
        copies.add(SnakeYamlOps.unwrap(loaded));
        copies.add(((Map<String, Object>) SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", loaded)).get("k"));
        copies.add(((Map<String, Object>) SnakeYamlOps.INSTANCE.mergeToMap(new LinkedHashMap<>(), Map.of("k", loaded))
                .result().orElseThrow()).get("k"));
        copies.add(((List<Object>) SnakeYamlOps.INSTANCE.mergeToList(new ArrayList<>(), loaded).result()
                .orElseThrow()).get(0));
        for (final Object copy : copies) {
            final List<Object> top = (List<Object>) ((Map<String, Object>) copy).get("a" + LEVELS);
            assertThat(top.get(0)).isSameAs(top.get(1));
        }
    }

    @Test
    @DisplayName("nested aliases in the key of a map are refused by wrap, unwrap and the copies, which copy keys "
            + "at each place")
    void aliasesInAKey() {
        final StringBuilder key = new StringBuilder("[&a0 [1,1]");
        for (int i = 1; i <= LEVELS; i++) {
            key.append(", &a").append(i).append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]");
        }
        final Object loaded = new Yaml().load("m: {? " + key + "] : 1}\n");
        final Object map = ((Map<?, ?>) loaded).get("m");

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SnakeYamlOps.unwrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", loaded))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(SnakeYamlOps.INSTANCE.mergeToMap(new LinkedHashMap<>(), Map.of("m", map)).error()).isPresent();
    }

    @Test
    @DisplayName("nested aliases that were not passed through wrap stay small in conversions into SnakeYAML and "
            + "are refused by conversions into Gson and Jackson")
    void conversionWithoutWrap() {
        final Object loaded = new Yaml().load(nestedAliases());
        final String top = "a" + LEVELS;

        assertThatThrownBy(() -> new Dynamic<>(SnakeYamlOps.INSTANCE, loaded).convert(GsonOps.INSTANCE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded))
                .isInstanceOf(IllegalArgumentException.class);
        @SuppressWarnings("unchecked")
        final List<Object> snake = (List<Object>) ((Map<String, Object>) SnakeYamlOps.INSTANCE
                .convertTo(SnakeYamlOps.INSTANCE, loaded)).get(top);
        assertThat(snake.get(0)).isSameAs(snake.get(1));
    }

    /**
     * Returns YAML with a binary value of 100,000 bytes and a list that refers to it 3,000 times.
     */
    static String binaryAliasYaml() {
        return "a: &a !!binary " + Base64.getEncoder().encodeToString(new byte[100_000])
                + "\nb: [" + "*a,".repeat(3000) + "1]\n";
    }

    @Test
    @DisplayName("a binary value that an alias puts in many places stays one object in wrap, unwrap and the copies")
    @SuppressWarnings("unchecked")
    void binaryAliases() {
        final Object loaded = new Yaml().load(binaryAliasYaml());
        final Object binary = ((Map<String, Object>) loaded).get("a");

        final Object wrapped = SnakeYamlOps.wrap(loaded);
        final Object unwrapped = SnakeYamlOps.unwrap(loaded);
        final Object set = SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", loaded);
        final Object merged = SnakeYamlOps.INSTANCE.mergeToMap(new LinkedHashMap<>(), Map.of("k", loaded))
                .result().orElseThrow();

        for (final Object copy : List.of(wrapped, unwrapped, ((Map<String, Object>) set).get("k"),
                ((Map<String, Object>) merged).get("k"))) {
            final List<Object> list = (List<Object>) ((Map<String, Object>) copy).get("b");
            assertThat(list).hasSize(3001);
            assertThat(list.get(0)).isSameAs(binary);
            assertThat(list.get(2999)).isSameAs(binary);
        }
    }

    @Test
    @DisplayName("a binary value that an alias puts in many places is converted without a copy per place")
    void binaryAliasesConverted() {
        final Object loaded = new Yaml().load(binaryAliasYaml());

        assertThat(new Dynamic<>(SnakeYamlOps.INSTANCE, loaded).convert(GsonOps.INSTANCE).value().isJsonObject())
                .isTrue();
        assertThat(JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded).isObject()).isTrue();
        assertThat(SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded)).isInstanceOf(Map.class);
    }

    @Test
    @DisplayName("nested aliases are refused when wrapped data is converted into each tree format")
    void wrappedAliasesIntoEveryTreeFormat() {
        final int levels = 40;
        final StringBuilder yaml = new StringBuilder("a0: &a0 [x, y, z]\n");
        for (int i = 1; i <= levels; i++) {
            yaml.append('a').append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a")
                    .append(i - 1).append("]\n");
        }
        final org.yaml.snakeyaml.LoaderOptions options = new org.yaml.snakeyaml.LoaderOptions();
        options.setMaxAliasesForCollections(1_000);
        final Object wrapped = SnakeYamlOps.wrap(new Yaml(options).load(yaml.toString()));

        for (final de.splatgames.aether.datafixers.codec.testsupport.Format format
                : de.splatgames.aether.datafixers.codec.testsupport.Format.values()) {
            if (format == de.splatgames.aether.datafixers.codec.testsupport.Format.SNAKE_YAML) {
                final Object copy = format.ops().convertTo(SnakeYamlOps.INSTANCE, wrapped);
                assertThat(SnakeYamlOps.INSTANCE.set(copy, "v", 1)).isNotNull();
                continue;
            }
            assertThatThrownBy(() -> format.ops().convertTo(SnakeYamlOps.INSTANCE, wrapped)).as("%s", format)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("occur more than once would make");
        }
    }
}
