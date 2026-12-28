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

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("nested aliases are converted once each, also far beyond the size of the input")
    void nestedAliases(final Format target) {
        final StringBuilder text = new StringBuilder("a0: &a0 [1, 1]\n");
        for (int i = 1; i <= 24; i++) {
            text.append("a").append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
        }
        final Object loaded = new Yaml().load(text.toString());

        final Dynamic<Object> converted = new Dynamic<>(target.ops(), target.ops().convertTo(YAML, loaded));
        final List<Object> top = converted.get("a24").asListStream().result().orElseThrow().map(Dynamic::value)
                .toList();
        assertThat(top).hasSize(2);
        assertThat(top.get(0)).isSameAs(top.get(1));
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
