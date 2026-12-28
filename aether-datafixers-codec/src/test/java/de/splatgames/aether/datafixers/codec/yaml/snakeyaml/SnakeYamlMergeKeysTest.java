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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Merges maps of SnakeYAML whose keys are no texts.
 */
@DisplayName("SnakeYamlOps.mergeToMap with keys that are no texts")
class SnakeYamlMergeKeysTest {

    @Test
    @DisplayName("keeps number, null and list keys of the second map")
    @SuppressWarnings("unchecked")
    void otherKeys() {
        final Map<Object, Object> other = new LinkedHashMap<>();
        other.put(1, "a");
        other.put(null, "b");
        other.put(SnakeYamlOps.YamlNull.INSTANCE, "c");
        other.put(List.of("k"), "d");
        final Map<Object, Object> map = new LinkedHashMap<>();
        map.put("x", 0);

        final Map<Object, Object> merged =
                (Map<Object, Object>) SnakeYamlOps.INSTANCE.mergeToMap(map, other).result().orElseThrow();

        assertThat(merged).containsOnlyKeys("x", 1, null, SnakeYamlOps.YamlNull.INSTANCE, List.of("k"));
        assertThat(merged.get(1)).isEqualTo("a");
    }
}
