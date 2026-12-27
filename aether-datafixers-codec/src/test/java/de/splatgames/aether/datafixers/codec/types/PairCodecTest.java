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

package de.splatgames.aether.datafixers.codec.types;

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Codecs.pair")
class PairCodecTest {

    @Test
    @DisplayName("reports an error instead of dropping one of two values")
    void neverDropsAValue() {
        assertThat(Codecs.pair(Codecs.STRING, Codecs.INT).encodeStart(GsonOps.INSTANCE, Pair.of("Alice", 30))
                .error().orElseThrow()).contains("pair").contains("a string").contains("a number");
        assertThat(Codecs.pair(Codecs.STRING, Codecs.STRING).encodeStart(GsonOps.INSTANCE, Pair.of("a", "a"))
                .isError()).isTrue();
        assertThat(Codecs.pair(Codecs.STRING.fieldOf("name").codec(), Codecs.INT)
                .encodeStart(GsonOps.INSTANCE, Pair.of("Alice", 30)).isError()).isTrue();
        assertThat(Codecs.pair(Codecs.INT, Codecs.STRING.fieldOf("name").codec())
                .encodeStart(GsonOps.INSTANCE, Pair.of(30, "Alice")).isError()).isTrue();
        assertThat(Codecs.pair(Codecs.STRING.fieldOf("name").codec(), Codecs.INT.listOf())
                .encodeStart(GsonOps.INSTANCE, Pair.of("Alice", List.of(1))).isError()).isTrue();
    }

    @Test
    @DisplayName("writes the second value if both codecs use the same field")
    void sameField() {
        assertThat(Codecs.pair(Codecs.INT.fieldOf("a").codec(), Codecs.INT.fieldOf("a").codec())
                .encodeStart(GsonOps.INSTANCE, Pair.of(1, 2)).result().orElseThrow()).hasToString("{\"a\":2}");
    }

    @Test
    @DisplayName("accepts a second codec that writes nothing")
    void unitWritesNothing() {
        assertThat(Codecs.pair(Codecs.INT, Codec.unit("x")).encodeStart(GsonOps.INSTANCE, Pair.of(30, "x"))
                .result().orElseThrow()).hasToString("30");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("de.splatgames.aether.datafixers.codec.types.Formats#all")
    @DisplayName("writes two fields into one object and reads them again")
    void twoFields(final String format, final Function<String, Dynamic<?>> json) {
        assertTwoFields(json.apply("{\"name\":\"Alice\",\"age\":30}"));
    }

    private static <T> void assertTwoFields(final Dynamic<T> data) {
        final Codec<Pair<String, Integer>> codec =
                Codec.pair(Codecs.STRING.fieldOf("name").codec(), Codecs.INT.fieldOf("age").codec());

        assertThat(codec.parse(data).result()).contains(Pair.of("Alice", 30));
        assertThat(codec.encodeStart(data.ops(), Pair.of("Alice", 30)).result()).contains(data.value());
    }
}
