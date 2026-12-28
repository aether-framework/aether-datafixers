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

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.SmallStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the copies that {@code set}, {@code remove} and the merge methods of the Gson and Jackson adapters make of
 * the map or list they change: as in 0.5.0, the whole tree below it is copied, so that changing a result in place
 * leaves the input as it is. The copy needs the same small stack at every depth and keeps to the limits of the
 * conversions.
 */
@DisplayName("Copies of set, remove and the merges")
class TreeCopyTest {

    private static final int VERY_DEEP = 50_000;

    private static final int MAX_DEPTH = GsonOps.MAX_DEPTH;

    /**
     * Nests objects with the one field {@code x}, {@code depth} levels in all, around the number 1.
     */
    private static Object nestedMaps(final DynamicOps<Object> ops, final int depth) {
        Object value = ops.createInt(1);
        for (int i = 0; i < depth; i++) {
            value = ops.createMap(Stream.of(Pair.of(ops.createString("x"), value)));
        }
        return value;
    }

    /**
     * Counts the objects on the way down the fields {@code x}.
     */
    private static int depthOf(final DynamicOps<Object> ops, final Object value) {
        int depth = 0;
        Object current = value;
        while (ops.getMapEntries(current).isSuccess()) {
            current = ops.get(current, "x");
            depth++;
        }
        return depth;
    }

    /**
     * Returns an object with the field {@code x}: arrays nested 60 levels deep, each of which holds the next one
     * twice, so that the tree below {@code x} has 2 to the power of 60 paths.
     */
    private static Object sharedArrays(final DynamicOps<Object> ops) {
        Object value = ops.createInt(1);
        for (int i = 0; i < 60; i++) {
            value = ops.createList(Stream.of(value, value));
        }
        return ops.createMap(Stream.of(Pair.of(ops.createString("x"), value)));
    }

    /**
     * Adds the field {@code b} to an object of Gson or Jackson in place, as code that uses the tree directly can.
     */
    private static void changeInPlace(final Object object) {
        if (object instanceof JsonObject gson) {
            gson.addProperty("b", 3);
        } else {
            ((ObjectNode) object).put("b", 3);
        }
    }

    /**
     * Returns an array of Gson or Jackson that holds itself.
     */
    private static Object arrayThatHoldsItself(final Format format) {
        final Object array = format.ops().emptyList();
        if (array instanceof JsonArray gson) {
            gson.add(gson);
        } else {
            ((ArrayNode) array).add((ArrayNode) array);
        }
        return array;
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("set, remove and the merges return a tree that shares no object or array with the input")
    void deepCopy(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object inner = ops.createMap(Stream.of(Pair.of(ops.createString("a"), ops.createInt(1))));
        final Object map = ops.createMap(Stream.of(Pair.of(ops.createString("x"), inner)));
        final Object list = ops.createList(Stream.of(inner));
        final String before = map.toString();
        final String listBefore = list.toString();

        final Object set = ops.set(map, "y", ops.createInt(2));
        final Object removed = ops.remove(map, "y");
        final Object merged = ops.mergeToMap(map, ops.createString("y"), ops.createInt(2)).result().orElseThrow();
        final Object mergedMap = ops.mergeToMap(map, ops.set(ops.emptyMap(), "y", ops.createInt(2)))
                .result().orElseThrow();
        final Object appended = ops.mergeToList(list, ops.createInt(2)).result().orElseThrow();
        final Object appendedInner = ops.getList(appended).result().orElseThrow().findFirst().orElseThrow();

        for (final Object result : new Object[]{set, removed, merged, mergedMap}) {
            assertThat(result).isNotSameAs(map);
            assertThat(ops.get(result, "x")).isNotSameAs(inner).isEqualTo(inner);
            changeInPlace(ops.get(result, "x"));
        }
        assertThat(appendedInner).isNotSameAs(inner).isEqualTo(inner);
        changeInPlace(appendedInner);

        assertThat(map.toString()).isEqualTo(before);
        assertThat(list.toString()).isEqualTo(listBefore);
        assertThat(ops.get(set, "y")).isEqualTo(ops.createInt(2));
        assertThat(ops.get(merged, "y")).isEqualTo(ops.createInt(2));
        assertThat(ops.get(mergedMap, "y")).isEqualTo(ops.createInt(2));
        assertThat(ops.getList(appended).result().orElseThrow()).hasSize(2);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("very deep data is copied in full on a small stack")
    void veryDeep(final Format format) throws Throwable {
        final DynamicOps<Object> ops = format.ops();
        final Object map = nestedMaps(ops, VERY_DEEP);
        final Object list = ops.createList(Stream.of(map));

        SmallStack.run(() -> {
            final Object set = ops.set(map, "y", ops.createInt(2));
            assertThat(ops.get(set, "y")).isEqualTo(ops.createInt(2));
            assertThat(ops.get(set, "x")).isNotSameAs(ops.get(map, "x"));
            assertThat(depthOf(ops, set)).isEqualTo(VERY_DEEP);
            assertThat(depthOf(ops, ops.remove(map, "y"))).isEqualTo(VERY_DEEP);
            assertThat(ops.mergeToMap(map, ops.createString("y"), ops.createInt(2)).isSuccess()).isTrue();
            assertThat(ops.mergeToMap(map, ops.emptyMap()).isSuccess()).isTrue();
            assertThat(ops.mergeToList(list, ops.createInt(2)).isSuccess()).isTrue();
        });
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("data nested deeper than MAX_DEPTH is refused by set and remove, and is an error of the merges")
    void deeperThanTheLimit(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object map = nestedMaps(ops, MAX_DEPTH + 1);
        final String tooDeep = "Lists and maps are nested deeper than " + MAX_DEPTH + " levels";

        assertThatThrownBy(() -> ops.set(map, "y", ops.createInt(2))).hasMessage(tooDeep);
        assertThatThrownBy(() -> ops.remove(map, "y")).hasMessage(tooDeep);
        assertThat(ops.mergeToMap(map, ops.createString("y"), ops.createInt(2)).error()).contains(tooDeep);
        assertThat(ops.mergeToMap(map, ops.emptyMap()).error()).contains(tooDeep);
        assertThat(depthOf(ops, ops.set(nestedMaps(ops, MAX_DEPTH), "y", ops.createInt(2)))).isEqualTo(MAX_DEPTH);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("an array that is held in very many places stops the copy instead of being copied for each place")
    void sharedValues(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object map = sharedArrays(ops);
        final Object list = ops.createList(IntStream.range(0, 3).mapToObj(i -> ops.get(map, "x")));
        final String repeats = "Lists and maps that occur more than once repeat more than 100000 values";

        assertThatThrownBy(() -> ops.set(map, "y", ops.createInt(2))).hasMessage(repeats);
        assertThatThrownBy(() -> ops.remove(map, "y")).hasMessage(repeats);
        assertThat(ops.mergeToMap(map, ops.emptyMap()).error()).contains(repeats);
        assertThat(ops.mergeToList(list, ops.createInt(2)).error()).contains(repeats);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("an array that holds itself is refused instead of being copied without end")
    void holdsItself(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object list = arrayThatHoldsItself(format);
        final Object map = ops.createMap(Stream.of(Pair.of(ops.createString("x"), list)));

        assertThatThrownBy(() -> ops.set(map, "y", ops.createInt(2))).hasMessage("A list or map contains itself");
        assertThat(ops.mergeToList(list, ops.createInt(2)).error()).contains("A list or map contains itself");
    }
}
