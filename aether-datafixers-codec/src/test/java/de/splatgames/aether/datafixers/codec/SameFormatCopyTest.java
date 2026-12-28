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
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.google.gson.JsonArray;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the copies that the adapters make within their own format: in {@code convertTo} with their own ops, in the
 * merge methods, in {@code set} and in {@code remove}. They follow at most {@code MAX_DEPTH} levels, count the values of
 * lists and maps that occur more than once, and refuse a list or map that contains itself.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Copies within one format")
class SameFormatCopyTest {

    private static final int MAX_DEPTH = Conversions.MAX_DEPTH;

    private static final String TOO_DEEP = "Lists and maps are nested deeper than " + MAX_DEPTH + " levels";

    private static final String REPEATS = "Lists, maps or sets that occur more than once repeat more than "
            + Conversions.MAX_REPEATED_VALUES + " values";

    /**
     * Far deeper than any stack holds without a limit.
     */
    private static final int VERY_DEEP = 50_000;

    /**
     * Nests lists and maps by turns, {@code depth} levels in all, around the number 1.
     */
    private static Object nested(final DynamicOps<Object> ops, final int depth) {
        Object value = ops.createInt(1);
        for (int i = 0; i < depth; i++) {
            value = i % 2 == 0
                    ? ops.createList(Stream.of(value))
                    : ops.createMap(Stream.of(Pair.of(ops.createString("x"), value)));
        }
        return value;
    }

    /**
     * Returns a map with the one entry {@code k}.
     */
    private static Object mapOf(final DynamicOps<Object> ops, final Object value) {
        return ops.createMap(Stream.of(Pair.of(ops.createString("k"), value)));
    }

    /**
     * Returns a list of numbers, {@code size} long.
     */
    private static Object numbers(final DynamicOps<Object> ops, final int size) {
        return ops.createList(IntStream.range(0, size).mapToObj(ops::createInt));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("merges and set put in a value whose result is MAX_DEPTH deep, and refuse one level more")
    void depthOfAValueThatIsPutIn(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object fits = nested(ops, MAX_DEPTH - 1);
        final Object tooDeep = nested(ops, MAX_DEPTH);

        assertThat(ops.mergeToList(ops.emptyList(), fits).isSuccess()).isTrue();
        assertThat(ops.mergeToMap(ops.emptyMap(), ops.createString("k"), fits).isSuccess()).isTrue();
        assertThat(ops.mergeToMap(ops.emptyMap(), mapOf(ops, fits)).isSuccess()).isTrue();
        assertThat(ops.set(ops.emptyMap(), "k", fits)).isNotNull();
        assertThat(ops.mergeToList(ops.emptyList(), tooDeep).error()).contains(TOO_DEEP);
        assertThat(ops.mergeToMap(ops.emptyMap(), ops.createString("k"), tooDeep).error()).contains(TOO_DEEP);
        assertThat(ops.mergeToMap(ops.emptyMap(), mapOf(ops, tooDeep)).error()).contains(TOO_DEEP);
        assertThatThrownBy(() -> ops.set(ops.emptyMap(), "k", tooDeep))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(TOO_DEEP);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("merges and set refuse a very deep value, and change a very deep map at its outer level only")
    void veryDeepData(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object deep = nested(ops, VERY_DEEP);
        final Object deepMap = mapOf(ops, deep);

        assertThat(ops.mergeToList(ops.emptyList(), deep).isError()).isTrue();
        assertThat(ops.mergeToMap(ops.emptyMap(), deepMap).isError()).isTrue();
        assertThatThrownBy(() -> ops.set(ops.emptyMap(), "a", deep)).isInstanceOf(IllegalArgumentException.class);
        final Object merged = ops.mergeToMap(deepMap, ops.createString("a"), ops.createInt(1)).result().orElseThrow();
        final Object set = ops.set(deepMap, "a", ops.createInt(1));
        final Object removed = ops.remove(set, "a");

        assertThat(ops.get(merged, "k")).isSameAs(deep);
        assertThat(ops.get(set, "k")).isSameAs(deep);
        assertThat(ops.get(removed, "k")).isSameAs(deep);
        assertThat(ops.get(removed, "a")).isNull();
        assertThat(ops.get(deepMap, "a")).isNull();
    }

    @Test
    @DisplayName("a list that a SnakeYAML tree built in Java holds twice counts towards MAX_REPEATED_VALUES")
    void sharedList() {
        final DynamicOps<Object> ops = Format.SNAKE_YAML.ops();
        final Object above = numbers(ops, Conversions.MAX_REPEATED_VALUES + 1);
        final Object twice = ops.createList(Stream.of(above, above));
        final Object half = numbers(ops, Conversions.MAX_REPEATED_VALUES / 2);

        assertThatThrownBy(() -> ops.convertTo(ops, twice))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(REPEATS);
        assertThat(ops.mergeToList(ops.emptyList(), twice).error()).contains(REPEATS);
        assertThatThrownBy(() -> ops.set(ops.emptyMap(), "k", twice))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(REPEATS);
        assertThat(ops.mergeToList(ops.emptyList(), ops.createList(Stream.of(half, half))).isSuccess()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("a node that a Gson or Jackson tree holds in several places is copied once per place")
    void sharedNodeOfATree(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object above = numbers(ops, Conversions.MAX_REPEATED_VALUES + 1);
        final Object twice = ops.createList(Stream.of(above, above));

        final Object copy = ops.convertTo(ops, twice);
        final Object merged = ops.mergeToList(ops.emptyList(), twice).result().orElseThrow();
        final Object set = ops.set(ops.emptyMap(), "k", twice);

        final List<Object> places = ops.getList(copy).result().orElseThrow().toList();
        assertThat(places).hasSize(2);
        assertThat(places.get(0)).isNotSameAs(places.get(1)).isNotSameAs(above);
        assertThat(ops.getList(places.get(1)).result().orElseThrow().count())
                .isEqualTo(Conversions.MAX_REPEATED_VALUES + 1L);
        assertThat(merged).isNotNull();
        assertThat(ops.get(set, "k")).isNotSameAs(twice);
    }

    @Test
    @DisplayName("an array of Gson or Jackson that contains itself is refused with a message that says so")
    void arrayThatContainsItself() {
        final JsonArray gson = new JsonArray();
        gson.add(gson);
        final ArrayNode jackson = JsonNodeFactory.instance.arrayNode();
        jackson.add(jackson);
        final String message = "A list, map or set contains itself";

        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, gson))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
        assertThat(GsonOps.INSTANCE.mergeToList(GsonOps.INSTANCE.emptyList(), gson).error()).contains(message);
        assertThatThrownBy(() -> JacksonJsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, jackson))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
        assertThat(JacksonJsonOps.INSTANCE.mergeToList(JacksonJsonOps.INSTANCE.emptyList(), jackson).error())
                .contains(message);
    }

    @Test
    @DisplayName("a ring of Gson or Jackson arrays almost MAX_DEPTH long is refused as one that contains itself")
    void longRingOfArrays() {
        final int length = MAX_DEPTH - 20;
        final JsonArray gson = new JsonArray();
        JsonArray gsonInner = gson;
        final ArrayNode jackson = JsonNodeFactory.instance.arrayNode();
        ArrayNode jacksonInner = jackson;
        for (int i = 1; i < length; i++) {
            final JsonArray nextGson = new JsonArray();
            gsonInner.add(nextGson);
            gsonInner = nextGson;
            jacksonInner = jacksonInner.addArray();
        }
        gsonInner.add(gson);
        jacksonInner.add(jackson);
        final String message = "A list, map or set contains itself";

        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, gson))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
        assertThatThrownBy(() -> JacksonJsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, jackson))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(message);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("a copy of a deep tree with several values on each level keeps every value in its place")
    void copyOfADeepTree(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        Object value = ops.createString("end");
        for (int i = 0; i < 200; i++) {
            value = i % 2 == 0
                    ? ops.createList(Stream.of(ops.createInt(i), value, ops.createString("s" + i)))
                    : ops.createMap(Stream.of(Pair.of(ops.createString("a"), ops.createInt(i)),
                    Pair.of(ops.createString("x"), value), Pair.of(ops.createString("b"), ops.createBoolean(true))));
        }

        final Object copy = ops.convertTo(ops, value);

        assertThat(copy).isEqualTo(value).isNotSameAs(value);
    }
}
