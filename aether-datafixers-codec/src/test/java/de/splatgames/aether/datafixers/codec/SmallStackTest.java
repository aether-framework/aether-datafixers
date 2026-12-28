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

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.SmallStack;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that conversions and the copies of {@code SnakeYamlOps} need the same small stack for every depth: on a
 * thread with a quarter of the usual stack, data nested {@code MAX_DEPTH} levels deep is converted or copied, and
 * one level more ends in an {@link IllegalArgumentException}, never in a {@link StackOverflowError}.
 */
@DisplayName("Conversions and copies on a small stack")
class SmallStackTest {

    private static final int MAX_DEPTH = GsonOps.MAX_DEPTH;

    private static final int MAX_KEY_DEPTH = Conversions.MAX_KEY_DEPTH;

    private static final String TOO_DEEP = "Lists and maps are nested deeper than " + MAX_DEPTH + " levels";

    /**
     * Nests lists and maps in turn, {@code depth} levels in all, around the text {@code "x"}.
     */
    private static Object nested(final DynamicOps<Object> ops, final int depth) {
        Object value = ops.createString("x");
        for (int i = 0; i < depth; i++) {
            value = i % 2 == 0
                    ? ops.createMap(Stream.of(Pair.of(ops.createString("k"), value)))
                    : ops.createList(Stream.of(value));
        }
        return value;
    }

    /**
     * Counts the lists and maps on the way down to the innermost value.
     */
    private static int depthOf(final DynamicOps<Object> ops, final Object value) {
        int depth = 0;
        Object current = value;
        while (true) {
            final Object inner = ops.get(current, "k");
            if (inner != null) {
                current = inner;
            } else if (ops.getList(current).isSuccess()) {
                current = ops.getList(current).result().orElseThrow().findFirst().orElseThrow();
            } else {
                return depth;
            }
            depth++;
        }
    }

    static Stream<Arguments> pairs() {
        return Arrays.stream(Format.values())
                .flatMap(source -> Arrays.stream(Format.values()).map(target -> Arguments.of(source, target)));
    }

    @ParameterizedTest(name = "{0} to {1}")
    @MethodSource("pairs")
    @DisplayName("convertTo converts MAX_DEPTH levels and refuses one more")
    void convertTo(final Format source, final Format target) throws Throwable {
        final Object atTheLimit = nested(source.ops(), MAX_DEPTH);
        final Object aboveTheLimit = nested(source.ops(), MAX_DEPTH + 1);

        SmallStack.run(() -> {
            final Object converted = target.ops().convertTo(source.ops(), atTheLimit);
            assertThat(depthOf(target.ops(), converted)).isEqualTo(MAX_DEPTH);
            assertThatThrownBy(() -> target.ops().convertTo(source.ops(), aboveTheLimit))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage(TOO_DEEP);
        });
    }

    @Test
    @DisplayName("SnakeYamlOps.wrap, unwrap, set and the merges copy MAX_DEPTH levels and refuse one more")
    void snakeYamlCopies() throws Throwable {
        final DynamicOps<Object> ops = SnakeYamlOps.INSTANCE;
        final Object atTheLimit = nested(ops, MAX_DEPTH);
        final Object aboveTheLimit = nested(ops, MAX_DEPTH + 1);

        SmallStack.run(() -> {
            assertThat(depthOf(ops, SnakeYamlOps.wrap(atTheLimit))).isEqualTo(MAX_DEPTH);
            assertThat(depthOf(ops, SnakeYamlOps.unwrap(atTheLimit))).isEqualTo(MAX_DEPTH);
            assertThat(depthOf(ops, ops.get(ops.set(ops.emptyMap(), "k", atTheLimit), "k"))).isEqualTo(MAX_DEPTH);
            assertThatThrownBy(() -> SnakeYamlOps.wrap(aboveTheLimit)).hasMessage(TOO_DEEP);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(aboveTheLimit)).hasMessage(TOO_DEEP);
            assertThatThrownBy(() -> ops.set(ops.emptyMap(), "k", aboveTheLimit)).hasMessage(TOO_DEEP);
            assertThat(ops.mergeToMap(ops.emptyMap(), ops.createString("k"), aboveTheLimit).error())
                    .contains(TOO_DEEP);
            assertThat(ops.mergeToList(ops.emptyList(), aboveTheLimit).error()).contains(TOO_DEEP);
        });
    }

    @Test
    @DisplayName("SnakeYamlOps.wrap copies a key of MAX_KEY_DEPTH levels and refuses one more")
    void snakeYamlKeys() throws Throwable {
        List<Object> key = new ArrayList<>(List.of("x"));
        for (int i = 1; i < MAX_KEY_DEPTH; i++) {
            key = new ArrayList<>(List.of(key));
        }
        final Map<Object, Object> atTheLimit = new LinkedHashMap<>();
        atTheLimit.put(key, "v");
        final Map<Object, Object> aboveTheLimit = new LinkedHashMap<>();
        aboveTheLimit.put(new ArrayList<>(List.of(key)), "v");

        SmallStack.run(() -> {
            assertThat(SnakeYamlOps.wrap(atTheLimit)).isEqualTo(atTheLimit);
            assertThatThrownBy(() -> SnakeYamlOps.wrap(aboveTheLimit))
                    .hasMessage("A key of a map holds lists and maps nested deeper than " + MAX_KEY_DEPTH + " levels");
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(aboveTheLimit))
                    .hasMessage("A key of a map holds lists and maps nested deeper than " + MAX_KEY_DEPTH + " levels");
        });
    }
}
