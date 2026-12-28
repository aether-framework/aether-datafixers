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
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Converts large data in which one text object stands in very many places, as ordinary fixes and trees built in Java
 * make it: a literal written into every entry, one default value added to every entry, literal keys. Such a text is
 * shared, never turned into text again, so no limit of the conversions applies to it.
 */
@DisplayName("Conversions of data that shares texts in many places")
class SharedLeavesTest {

    private static final int ENTRIES = 200_000;

    private static final String DEFAULT = "A default description of fifty-nine characters, as a fix.";

    /**
     * Returns a list of {@link #ENTRIES} maps, each with the field {@code id} and the very same {@code value} under
     * {@code desc}, as a fix that adds one default value to every entry writes it.
     */
    private static Object withOneDefault(final DynamicOps<Object> ops, final Object value) {
        return ops.createList(IntStream.range(0, ENTRIES).mapToObj(i ->
                ops.set(ops.createMap(Stream.of(Pair.of(ops.createString("id"), ops.createInt(i)))), "desc", value)));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("one default value in every entry converts to every format")
    void oneDefaultValue(final Format source) {
        final DynamicOps<Object> ops = source.ops();
        final Object data = withOneDefault(ops, ops.createString(DEFAULT));

        for (final Format target : new Format[]{Format.GSON, Format.JACKSON_JSON, Format.SNAKE_YAML}) {
            final Object converted = target.ops().convertTo(ops, data);
            final List<Dynamic<Object>> entries = new Dynamic<>(target.ops(), converted).asListStream()
                    .result().orElseThrow().toList();
            assertThat(entries).hasSize(ENTRIES);
            assertThat(entries.get(ENTRIES - 1).get("desc").asString().result()).contains(DEFAULT);
        }
    }

    @Test
    @DisplayName("a literal text in a million entries of SnakeYAML data converts and copies")
    void literalInManyEntries() {
        final List<Object> entries = new ArrayList<>();
        for (int i = 0; i < 1_000_000; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("status", "ACTIVE-STATUS-OF-AN-ENTRY-THAT-A-FIX-WROTE-AS-ONE-LITERAL-TEXT-OBJECT");
            entries.add(entry);
        }

        assertThat((List<?>) SnakeYamlOps.wrap(entries)).hasSize(1_000_000);
        assertThat(Format.GSON.ops().convertTo(SnakeYamlOps.INSTANCE, entries).toString()).isNotEmpty();
        assertThat((List<?>) SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, entries)).hasSize(1_000_000);
    }

    @Test
    @DisplayName("literal keys in many maps of a tree built in Java convert to every format")
    void literalKeys() {
        final String[] keys = IntStream.range(0, 10).mapToObj(i -> "field-" + i + "-of-a-tree-built-in-java-code")
                .toArray(String[]::new);
        final List<Object> maps = new ArrayList<>();
        for (int i = 0; i < 110_000; i++) {
            final Map<String, Object> map = new LinkedHashMap<>();
            for (final String key : keys) {
                map.put(key, i);
            }
            maps.add(map);
        }

        for (final Format target : Format.values()) {
            assertThat(new Dynamic<>(target.ops(), target.ops().convertTo(SnakeYamlOps.INSTANCE, maps))
                    .asListStream().result().orElseThrow().count()).isEqualTo(110_000);
        }
    }
}
