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
import org.yaml.snakeyaml.Yaml;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Two keys of a YAML map that become the same string are named by their positions and length, not by their text: keys
 * come from the data, and a message can reach a log.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps names keys that become the same string by position")
class SnakeYamlKeyMessageTest {

    @Test
    @DisplayName("wrap names the entries, not the key")
    void wrap() {
        final Object loaded = new Yaml()
                .load("{SECRET-1234-5678: a, ? [SECRET-1234-5678]: b, \"[SECRET-1234-5678]\": c}");

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Two keys of a YAML map become the same string, a text of 18 characters: the keys of"
                        + " entries 2 and 3")
                .hasMessageNotContaining("SECRET");
    }

    @Test
    @DisplayName("reading a map of Java with the key 1 and the key \"1\" names the entries, not the key")
    void javaMap() {
        final Map<Object, Object> map = new LinkedHashMap<>();
        map.put("first", 0);
        map.put(1, "a");
        map.put("1", "b");

        final String message = SnakeYamlOps.INSTANCE.getMapEntries(map).error().orElseThrow();

        assertThat(message).isEqualTo("Two keys of a YAML map become the same string, a text of 1 characters: the keys"
                + " of entries 2 and 3");
    }
}
