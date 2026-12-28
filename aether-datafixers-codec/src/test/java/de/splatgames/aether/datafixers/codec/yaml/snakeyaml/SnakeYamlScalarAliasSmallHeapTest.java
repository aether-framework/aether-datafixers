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

import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Puts one value that is no list or map into very many places, as a YAML alias does, for every kind of such value
 * that SnakeYAML can load. The build runs this class with a small heap.
 *
 * <p>In values, the value is shared and never turned into text, so wrap, the copies and the conversions keep it as
 * one object and succeed. In a key of a map that is a list, a conversion writes the key as text once per place, so a
 * long value there ends with an exception before that text is built.</p>
 */
@DisplayName("SnakeYamlOps with one value that is no list or map in very many places, in a small heap")
class SnakeYamlScalarAliasSmallHeapTest {

    private static final int PLACES = 200_000;

    private static final String KEY_TEXT = "Keys of maps that are no texts would be written with more than";

    /**
     * Every kind of value that is no list or map, and whether its text is long enough to matter in a key.
     */
    static Stream<Arguments> kinds() {
        final String digits = "1" + "0123456789".repeat(100).substring(1);
        return Stream.of(
                Arguments.of("text of 1000 characters", "x".repeat(1000), true),
                Arguments.of("integer of 1000 digits", new BigInteger(digits), true),
                Arguments.of("decimal of 1000 digits", new BigDecimal(digits + ".5"), true),
                Arguments.of("binary value of 100000 bytes", new byte[100_000], false),
                Arguments.of("date", new Date(0), false),
                Arguments.of("double", 1.5e300, false),
                Arguments.of("long", Long.MAX_VALUE, false),
                Arguments.of("integer", 7, false),
                Arguments.of("boolean", Boolean.TRUE, false));
    }

    private static Map<String, Object> inValues(final Object value) {
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("b", new ArrayList<>(Collections.nCopies(PLACES, value)));
        return data;
    }

    private static Map<Object, Object> inAKey(final Object value) {
        final Map<Object, Object> data = new LinkedHashMap<>();
        data.put(new ArrayList<>(Collections.nCopies(PLACES, value)), 1);
        return data;
    }

    @SuppressWarnings("unchecked")
    private static int sizeOfB(final DynamicOps<?> ops, final Object converted) {
        final DynamicOps<Object> any = (DynamicOps<Object>) ops;
        return (int) any.getList(any.get(converted, "b")).result().orElseThrow().count();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kinds")
    @DisplayName("in values, wrap, the copies and the conversions keep the value as one object")
    void inValues(final String kind, final Object value, final boolean longText) {
        final Map<String, Object> data = inValues(value);

        final Object wrapped = SnakeYamlOps.wrap(data);
        final Object set = SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "c", wrapped);

        assertThat(((List<?>) ((Map<?, ?>) wrapped).get("b")).get(PLACES - 1)).isSameAs(value);
        assertThat(((Map<?, ?>) set).get("c")).isNotSameAs(wrapped);
        assertThat(sizeOfB(GsonOps.INSTANCE, GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped)))
                .isEqualTo(PLACES);
        assertThat(sizeOfB(JacksonJsonOps.INSTANCE, JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped)))
                .isEqualTo(PLACES);
        assertThat(sizeOfB(SnakeYamlOps.INSTANCE, SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped)))
                .isEqualTo(PLACES);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kinds")
    @DisplayName("in a key that is a list, wrap keeps the key, and a conversion ends before writing a long one as text")
    void inAKey(final String kind, final Object value, final boolean longText) {
        final Map<Object, Object> data = inAKey(value);

        final Object wrapped = SnakeYamlOps.wrap(data);
        assertThat(((Map<?, ?>) wrapped).keySet().iterator().next()).isInstanceOf(List.class);

        if (longText) {
            assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith(KEY_TEXT);
            assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith(KEY_TEXT);
        } else {
            final Map<?, ?> converted = (Map<?, ?>) SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped);
            assertThat(converted).hasSize(1);
            assertThat(converted.keySet().iterator().next().toString().length())
                    .isLessThan(Conversions.MAX_KEY_TEXT + 1);
        }
    }

    @Test
    @DisplayName("an integer of 1000 digits that aliases put into a key of 200000 elements, as loaded from YAML")
    void loadedIntegerInAKey() {
        final StringBuilder yaml = new StringBuilder("a: &a 1").append("0123456789".repeat(100), 1, 1000)
                .append("\nm: {? [");
        for (int i = 0; i < PLACES; i++) {
            yaml.append(i == 0 ? "*a" : ",*a");
        }
        yaml.append("] : 1}\n");
        final Object wrapped = SnakeYamlOps.wrap(new Yaml().load(yaml.toString()));

        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith(KEY_TEXT);
    }

    @Test
    @DisplayName("an integer of 1000 digits as the key of 150000 maps is a long key once per map")
    void integerAsTheKeyOfManyMaps() {
        final BigInteger key = new BigInteger("1" + "0".repeat(999));
        final List<Object> maps = new ArrayList<>();
        for (int i = 0; i < 150_000; i++) {
            final Map<Object, Object> map = new LinkedHashMap<>();
            map.put(key, i);
            maps.add(map);
        }
        final Object wrapped = SnakeYamlOps.wrap(maps);

        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith(KEY_TEXT);
    }
}
