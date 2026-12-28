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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A result in which a fix put one default map into many entries is written by SnakeYAML without aliases, and read again
 * with the default options of SnakeYAML, as in 0.5.0.
 */
@DisplayName("SnakeYAML writes and reads results with one default in many entries")
class SnakeYamlRoundTripTest {

    @ParameterizedTest(name = "{0} entries")
    @ValueSource(ints = {51, 200, 5_000})
    @DisplayName("entries replaced by one default are written without aliases and read with the default options")
    @SuppressWarnings("unchecked")
    void entriesReplacedByOneDefault(final int count) {
        final Map<String, Object> root = new LinkedHashMap<>();
        final List<Object> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            entries.add(new LinkedHashMap<>(Map.of("id", i)));
        }
        root.put("entries", entries);
        final Dynamic<Object> input = new Dynamic<>(SnakeYamlOps.INSTANCE, SnakeYamlOps.wrap(root));
        final Dynamic<Object> fallback = input.emptyMap().set("x", input.createInt(1)).set("y", input.createInt(2));

        final Dynamic<Object> replaced = input.update("entries", list -> list.createList(
                list.asListStream().result().orElseThrow().map(entry -> fallback)));
        final Dynamic<Object> result = replaced.set("v", replaced.createInt(2));
        final String text = new Yaml().dump(SnakeYamlOps.unwrap(result.value()));

        assertThat(text).doesNotContain("&id").doesNotContain("*id");
        final Map<String, Object> read = new Yaml().load(text);
        assertThat((List<Object>) read.get("entries")).hasSize(count).allMatch(Map.of("x", 1, "y", 2)::equals);
    }
}
