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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Copies YAML whose aliases stand for far more values than its text has. The build runs this class with a small
 * heap, in which the copy must end with an exception.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps with nested aliases in a small heap")
class SnakeYamlAliasSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    @Test
    @DisplayName("nested aliases are copied once by wrap and unwrap, and each copy takes all places of its alias")
    void twentyFourLevels() {
        final StringBuilder text = new StringBuilder("a0: &a0 [1,1]\n");
        for (int i = 1; i <= 24; i++) {
            text.append("a").append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]\n");
        }
        final Object loaded = new Yaml().load(text.toString());

        final Object unwrapped = Objects.requireNonNull(SnakeYamlOps.unwrap(loaded));
        for (final Object copy : List.of(SnakeYamlOps.wrap(loaded), unwrapped)) {
            final List<?> top = (List<?>) ((Map<?, ?>) copy).get("a24");
            assertThat(top.get(0)).isSameAs(top.get(1)).isSameAs(((Map<?, ?>) copy).get("a23"))
                    .isNotSameAs(((Map<?, ?>) loaded).get("a23"));
        }
    }

    @Test
    @DisplayName("nested aliases in the key of a map are refused by wrap, unwrap and the copies")
    void aliasesInAKey() {
        final StringBuilder key = new StringBuilder("[&a0 [1,1]");
        for (int i = 1; i <= 24; i++) {
            key.append(", &a").append(i).append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]");
        }
        final Object loaded = new Yaml().load("m: {? " + key + "] : 1}\n");
        final Object map = ((Map<?, ?>) loaded).get("m");

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SnakeYamlOps.unwrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", loaded))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(SnakeYamlOps.INSTANCE.mergeToMap(map, new LinkedHashMap<>()).error()).isPresent();
    }

    @Test
    @DisplayName("nested aliases that were not passed through wrap are refused by a conversion to another format")
    void conversionWithoutWrap() {
        final StringBuilder text = new StringBuilder("a0: &a0 [1,1]\n");
        for (int i = 1; i <= 24; i++) {
            text.append("a").append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]\n");
        }
        final Object loaded = new Yaml().load(text.toString());

        assertThatThrownBy(() -> new Dynamic<>(SnakeYamlOps.INSTANCE, loaded).convert(GsonOps.INSTANCE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
