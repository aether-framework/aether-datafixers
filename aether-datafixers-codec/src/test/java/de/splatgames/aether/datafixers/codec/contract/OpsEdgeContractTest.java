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

package de.splatgames.aether.datafixers.codec.contract;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * The documented edge cases of {@code createMap}, {@code createList} and the merge methods, the same in all six
 * adapters.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Creation and merge edges of all six adapters")
class OpsEdgeContractTest {

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("createMap keeps the last value of a duplicate key at the place of the first, skips a null key, and "
            + "turns a null value into the null of the format")
    void createMapEdges(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object map = ops.createMap(Stream.of(
                Pair.of(ops.createString("a"), ops.createInt(1)),
                Pair.of(ops.createString("b"), ops.createInt(2)),
                Pair.of(null, ops.createInt(3)),
                Pair.of(ops.createString("a"), ops.createInt(4)),
                Pair.of(ops.createString("c"), null)));
        final Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("a", 4);
        expected.put("b", 2);
        expected.put("c", Trees.NULL);
        assertThat(Trees.mismatch(Trees.expectedIn(format, expected), Trees.read(ops, map))).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("createMap turns a number or boolean key into its text")
    void createMapTurnsScalarKeysIntoText(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object map = ops.createMap(Stream.of(
                Pair.of(ops.createInt(1), ops.createString("one")),
                Pair.of(ops.createBoolean(true), ops.createString("yes")),
                Pair.of(ops.createLong(-5L), ops.createString("minus"))));
        assertThat(Trees.read(ops, map)).isEqualTo(Map.of("1", "one", "true", "yes", "-5", "minus"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("createList and createMap hold the given objects, not copies")
    void creationDoesNotCopy(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object inner = ops.emptyMap();
        final Object list = ops.createList(Stream.of(inner));
        final Object map = ops.createMap(Stream.of(Pair.of(ops.createString("k"), inner)));
        assertAll(
                () -> assertThat(ops.getList(list).result().orElseThrow().findFirst()).containsSame(inner),
                () -> assertThat(ops.get(map, "k")).isSameAs(inner));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("mergeToMap with a key that is no text is an error, and the map stays as it is")
    void mergeToMapRejectsKeyThatIsNoText(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object map = ops.set(ops.emptyMap(), "a", ops.createInt(1));
        for (final Object key : List.of(ops.createInt(1), ops.createBoolean(true), ops.emptyMap(), ops.emptyList(),
                ops.empty())) {
            assertThat(ops.mergeToMap(map, key, ops.createInt(2)).isError()).as("key %s", key).isTrue();
        }
        assertThat(Trees.read(ops, map)).isEqualTo(Map.of("a", 1));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("the merge methods are an error for a first argument that is no list or map, never an exception")
    void mergeOnWrongShapes(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object value = ops.createInt(1);
        for (final Object shape : List.of(ops.createInt(1), ops.createString("s"), ops.createBoolean(false))) {
            assertAll(String.valueOf(shape),
                    () -> assertThat(ops.mergeToList(shape, value).isError()).isTrue(),
                    () -> assertThat(ops.mergeToMap(shape, ops.createString("k"), value).isError()).isTrue(),
                    () -> assertThat(ops.mergeToMap(shape, ops.emptyMap()).isError()).isTrue(),
                    () -> assertThat(ops.mergeToMap(ops.emptyMap(), shape).isError()).isTrue());
        }
        assertAll(
                () -> assertThat(ops.mergeToList(ops.emptyMap(), value).isError()).isTrue(),
                () -> assertThat(ops.mergeToMap(ops.emptyList(), ops.createString("k"), value).isError()).isTrue(),
                () -> assertThat(ops.mergeToMap(ops.emptyList(), ops.emptyMap()).isError()).isTrue());
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("remove on data that is no map returns the same data")
    void removeOnOtherShapes(@NotNull final Format format) {
        final DynamicOps<Object> ops = format.ops();
        for (final Object shape : List.of(ops.createInt(1), ops.createString("s"), ops.emptyList(), ops.empty())) {
            assertThat(ops.remove(shape, "k")).isSameAs(shape);
            assertThat(ops.has(shape, "k")).isFalse();
            assertThat(ops.get(shape, "k")).isNull();
        }
    }
}
