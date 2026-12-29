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
import de.splatgames.aether.datafixers.api.util.Pair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks what {@link SnakeYamlOps#unwrap(Object)} gives to {@code Yaml.dump}: a list or map in several places is
 * written in full at each place within the limits, and once with aliases beyond them.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps.unwrap for Yaml.dump")
class SnakeYamlUnwrapDumpTest {

    private static final SnakeYamlOps OPS = SnakeYamlOps.INSTANCE;

    /**
     * Returns a map with the given number of fields, as a fix would write it as a default.
     */
    private static Map<String, Object> defaults(final int fields) {
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < fields; i++) {
            map.put("field" + i, i);
        }
        return map;
    }

    @ParameterizedTest(name = "{0} entries")
    @ValueSource(ints = {200, 20_000})
    @DisplayName("a default map that a fix put into every entry is written in full at each place")
    void defaultInEveryEntryIsWrittenInFull(final int entries) {
        final List<Object> list = new ArrayList<>();
        for (int i = 0; i < entries; i++) {
            list.add(Map.of("id", i));
        }
        final Dynamic<Object> input = new Dynamic<>(OPS, SnakeYamlOps.wrap(Map.of("entries", list)));
        final Dynamic<Object> pos = new Dynamic<>(OPS, SnakeYamlOps.wrap(defaults(10)));
        final Dynamic<Object> migrated = input.update("entries", l -> l.createList(
                l.asListStream().getOrThrow(IllegalStateException::new).map(e -> new Dynamic<>(OPS, OPS.createMap(
                        Stream.of(Pair.of(OPS.createString("id"), e.get("id").value()),
                                Pair.of(OPS.createString("pos"), pos.value())))))));
        final List<?> shared = (List<?>) OPS.get(migrated.value(), "entries");
        assertThat(OPS.get(shared.get(0), "pos")).isSameAs(OPS.get(shared.get(entries - 1), "pos"));

        final Object unwrapped = Objects.requireNonNull(SnakeYamlOps.unwrap(migrated.value()));
        final String text = new Yaml().dump(unwrapped);

        final List<?> copied = (List<?>) ((Map<?, ?>) unwrapped).get("entries");
        assertThat(((Map<?, ?>) copied.get(0)).get("pos")).isEqualTo(defaults(10))
                .isNotSameAs(((Map<?, ?>) copied.get(entries - 1)).get("pos"));
        assertThat(text).doesNotContain("&id").doesNotContain("*id");
        if (entries == 200) {
            assertThat(new Yaml().<Object>load(text)).isEqualTo(unwrapped);
        }
    }

    @Test
    @Timeout(60)
    @DisplayName("nested aliases stay one copy for all places, and Yaml.dump writes them once with aliases")
    void nestedAliasesStayShared() {
        final StringBuilder text = new StringBuilder("a0: &a0 [");
        for (int i = 0; i < 1000; i++) {
            text.append(i).append(',');
        }
        text.append("0]\n");
        for (int level = 1; level <= 9; level++) {
            final String earlier = "*a" + (level - 1);
            text.append('a').append(level).append(": &a").append(level).append(" [")
                    .append(String.join(", ", List.of(earlier, earlier, earlier, earlier, earlier))).append("]\n");
        }
        final Object loaded = new Yaml().load(text.toString());

        final Object unwrapped = Objects.requireNonNull(SnakeYamlOps.unwrap(SnakeYamlOps.wrap(loaded)));
        final String dumped = new Yaml().dump(unwrapped);

        final List<?> top = (List<?>) ((Map<?, ?>) unwrapped).get("a9");
        assertThat(top.get(0)).isSameAs(top.get(4)).isSameAs(((Map<?, ?>) unwrapped).get("a8"));
        assertThat(dumped).contains("*id").hasSizeLessThan(4 * text.length());
    }
}
