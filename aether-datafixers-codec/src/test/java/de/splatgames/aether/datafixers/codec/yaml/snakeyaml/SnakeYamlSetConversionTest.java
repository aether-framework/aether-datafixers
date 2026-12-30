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

import org.assertj.core.api.InstanceOfAssertFactories;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that {@link SnakeYamlOps#convertTo} of SnakeYAML data into SnakeYAML keeps a {@code !!set} a set, as a
 * migration of the command line converts the data that a fix leaves as it is.
 *
 * @author Erik Pförtner
 * @since 0.5.2
 */
@DisplayName("SnakeYamlOps.convertTo of sets")
class SnakeYamlSetConversionTest {

    @NotNull
    private static Map<?, ?> convert(@NotNull final String yaml) {
        final Object wrapped = SnakeYamlOps.wrap(new Yaml().load(yaml));
        return (Map<?, ?>) SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped);
    }

    @Test
    @DisplayName("keeps a set with its elements in their order")
    void keepsASet() {
        final Map<?, ?> converted = convert("tags: !!set {b, a, c}\n");

        assertThat(converted.get("tags")).isInstanceOf(Set.class).asInstanceOf(
                InstanceOfAssertFactories.ITERABLE).containsExactly("b", "a", "c");
    }

    @Test
    @DisplayName("keeps an empty set")
    void keepsAnEmptySet() {
        final Map<?, ?> converted = convert("tags: !!set {}\n");

        assertThat(converted.get("tags")).isEqualTo(Set.of());
    }

    @Test
    @DisplayName("keeps a set inside a map and a list")
    void keepsNestedSets() {
        final Map<?, ?> converted = convert("m: {s: !!set {a}}\nl: [!!set {b}]\n");

        assertThat(((Map<?, ?>) converted.get("m")).get("s")).isEqualTo(new LinkedHashSet<>(List.of("a")));
        assertThat(((List<?>) converted.get("l")).get(0)).isEqualTo(new LinkedHashSet<>(List.of("b")));
    }

    @Test
    @DisplayName("keeps a null element of a set as null")
    void keepsANullElement() {
        final Map<?, ?> converted = convert("tags: !!set {~, b}\n");

        assertThat(converted.get("tags")).isEqualTo(new LinkedHashSet<>(Arrays.asList(null, "b")));
    }

    @Test
    @DisplayName("copies a set with a list as element, and the list, so that the result shares nothing")
    void copiesTheElements() {
        final Object wrapped = SnakeYamlOps.wrap(new Yaml().load("tags: !!set {? [a, 1]}\n"));
        final Set<?> input = (Set<?>) ((Map<?, ?>) wrapped).get("tags");

        final Map<?, ?> converted = (Map<?, ?>) SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped);
        final Set<?> output = (Set<?>) converted.get("tags");

        assertThat(output).isEqualTo(Set.of(List.of("a", 1))).isNotSameAs(input);
        assertThat(output.iterator().next()).isNotSameAs(input.iterator().next());
    }
}
