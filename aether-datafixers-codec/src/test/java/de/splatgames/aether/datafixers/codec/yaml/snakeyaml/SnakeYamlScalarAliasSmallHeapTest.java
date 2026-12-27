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

import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Copies YAML with many aliases to one large binary value or text in a small heap. The build runs this class with a
 * small heap, in which the copy must end with an exception.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps with aliases to large values in a small heap")
class SnakeYamlScalarAliasSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    @Test
    @DisplayName("3000 aliases to a binary value of 100000 bytes are refused by wrap and a conversion")
    void binary() {
        final Object loaded = new Yaml().load(SnakeYamlScalarAliasTest.binary(100_000, 3_000));

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SnakeYamlOps.unwrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("200000 aliases to a text of 1000 characters are refused by wrap and a conversion")
    void text() {
        final Object loaded = new Yaml().load(SnakeYamlScalarAliasTest.text(1_000, 200_000));

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
