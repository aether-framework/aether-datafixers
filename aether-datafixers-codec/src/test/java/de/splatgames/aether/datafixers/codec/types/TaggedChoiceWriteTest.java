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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Writing a tagged choice")
class TaggedChoiceWriteTest {

    private static final Type<Pair<String, Dynamic<?>>> TYPE =
            Type.taggedChoice("type", Map.of("player", Type.PASSTHROUGH, "npc", Type.PASSTHROUGH));

    private static <T> DataResult<T> write(final String tag, final Dynamic<T> data) {
        return TYPE.write(Pair.of(tag, data), data.ops()).map(Dynamic::value);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("de.splatgames.aether.datafixers.codec.types.Formats#all")
    @DisplayName("the tag of the pair decides")
    void tagOfThePairDecides(final String format, final Function<String, Dynamic<?>> json) {
        assertThat((Object) write("npc", json.apply("{\"type\":\"player\",\"x\":1}")).result().orElseThrow())
                .isEqualTo(json.apply("{\"type\":\"npc\",\"x\":1}").value());
        assertThat((Object) write("npc", json.apply("{\"x\":1}")).result().orElseThrow())
                .isEqualTo(json.apply("{\"type\":\"npc\",\"x\":1}").value());
        assertThat((Object) write("npc", json.apply("null")).result().orElseThrow())
                .isEqualTo(json.apply("{\"type\":\"npc\"}").value());

        final Dynamic<?> unchanged = json.apply("{\"x\":1,\"type\":\"player\",\"y\":[true]}");
        final Pair<String, Dynamic<?>> read = TYPE.read(unchanged).result().orElseThrow();
        assertThat((Object) write(read.first(), read.second()).result().orElseThrow()).isEqualTo(unchanged.value());
    }

    @Test
    @DisplayName("data that is not an object is an error and not dropped")
    void dataThatIsNoObject() {
        assertThat(TYPE.write(Pair.of("npc", Formats.gson("[1]")), GsonOps.INSTANCE).error().orElseThrow())
                .contains("not an object: a list");
    }
}
