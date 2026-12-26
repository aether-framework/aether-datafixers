/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.howto.ops;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.examples.docs.types.JavaOps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The tables of the page "Dynamic operations", for every format adapter. */
class DynamicOperationsTest {

    private static final String SETTINGS =
            "{'theme':'dark','author':null,'zoom':1.75,'recent':['a.md'],'window':{'width':1}}";

    static Stream<DynamicOps<?>> adapters() {
        return Stream.of(GsonOps.INSTANCE, JacksonJsonOps.INSTANCE, JacksonYamlOps.INSTANCE,
                JacksonTomlOps.INSTANCE, JacksonXmlOps.INSTANCE, SnakeYamlOps.INSTANCE,
                JavaOps.INSTANCE);
    }

    static Stream<DynamicOps<?>> adaptersWithNull() {
        return adapters().filter(ops -> ops != JacksonTomlOps.INSTANCE);
    }

    @Test
    void tomlDataHasNoFieldWithNull() {
        Dynamic<JsonNode> data = data(JacksonTomlOps.INSTANCE, SETTINGS);

        assertThat(names(data)).containsExactly("theme", "zoom", "recent", "window");
        assertThat(names(data.set("theme", data.empty()))).containsExactly("zoom", "recent", "window");
        assertThatThrownBy(() -> data(JacksonTomlOps.INSTANCE, "{'recent':['a.md',null]}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @MethodSource("adaptersWithNull")
    <T> void fieldMethods(DynamicOps<T> ops) {
        Dynamic<T> data = data(ops, SETTINGS);
        Dynamic<T> text = data.createString("dark");
        Dynamic<T> value = data.createString("new");

        assertThat(data.get("missing")).isNull();
        assertThat(data.get("author")).isEqualTo(data.empty());
        assertThat(text.get("theme")).isNull();

        assertThat(data.getOptional("missing")).isEmpty();
        assertThat(data.getOptional("author")).contains(data.empty());
        assertThat(text.getOptional("theme")).isEmpty();

        assertThat(data.getOrEmpty("missing")).isEqualTo(data.emptyMap());
        assertThat(data.getOrEmpty("author")).isEqualTo(data.empty());
        assertThat(text.getOrEmpty("theme")).isEqualTo(data.emptyMap());

        assertThat(data.has("missing")).isFalse();
        assertThat(data.has("author")).isTrue();
        assertThat(text.has("theme")).isFalse();

        assertThat(data.set("missing", value).get("missing")).isEqualTo(value);
        assertThat(names(data.set("missing", value)))
                .containsExactly("theme", "author", "zoom", "recent", "window", "missing");
        assertThat(data.set("author", value).get("author")).isEqualTo(value);
        assertThat(names(data.set("author", value))).isEqualTo(names(data));
        assertThat(text.set("theme", value)).isEqualTo(data.emptyMap().set("theme", value));

        assertThat(data.remove("missing")).isEqualTo(data);
        assertThat(data.remove("author").has("author")).isFalse();
        assertThat(text.remove("theme")).isEqualTo(text);

        Function<Dynamic<T>, Dynamic<T>> change = old -> value;
        assertThat(data.update("missing", change)).isEqualTo(data);
        assertThat(data.update("author", change).get("author")).isEqualTo(value);
        assertThat(text.update("theme", change)).isEqualTo(text);

        assertThat(data).isEqualTo(data(ops, SETTINGS));
    }

    @ParameterizedTest
    @MethodSource("adapters")
    <T> void readingAValueOfAnotherType(DynamicOps<T> ops) {
        Dynamic<T> data = data(ops, SETTINGS);
        Dynamic<T> number = data.createInt(1);
        Dynamic<T> text = data.createString("1");

        List<Dynamic<T>> notANumber = List.of(data.empty(), text, data, data.createBoolean(true));
        assertThat(notANumber).allSatisfy(wrong -> {
            assertThat(wrong.isNumber()).isFalse();
            assertError(wrong.asNumber());
            assertError(wrong.asInt());
            assertError(wrong.asLong());
            assertError(wrong.asShort());
            assertError(wrong.asByte());
            assertError(wrong.asDouble());
            assertError(wrong.asFloat());
        });
        assertThat(List.of(data.empty(), number, data, data.createBoolean(true))).allSatisfy(wrong -> {
            assertThat(wrong.isString()).isFalse();
            assertError(wrong.asString());
        });
        assertThat(List.of(data.empty(), number, data, data.createString("true"))).allSatisfy(wrong -> {
            assertThat(wrong.isBoolean()).isFalse();
            assertError(wrong.asBoolean());
        });
        assertThat(List.of(data.empty(), number, data)).allSatisfy(wrong -> {
            assertThat(wrong.isList()).isFalse();
            assertError(wrong.asListStream());
        });
        assertThat(List.of(data.empty(), number, data.emptyList())).allSatisfy(wrong -> {
            assertThat(wrong.isMap()).isFalse();
            assertError(wrong.asMapStream());
        });
        assertThat(data.emptyList().asListStream().result().orElseThrow()).isEmpty();
        assertThat(data.emptyMap().asMapStream().result().orElseThrow()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("adapters")
    <T> void numbersAreCutToTheTypeYouAskFor(DynamicOps<T> ops) {
        Dynamic<T> data = data(ops, SETTINGS);

        assertThat(data.createDouble(3.7).asInt().result()).contains(3);
        assertThat(data.createDouble(-3.7).asInt().result()).contains(-3);
        assertThat(data.createLong(3_000_000_000L).asInt().result()).contains(-1294967296);
        assertThat(data.createLong(3_000_000_000L).asLong().result()).contains(3_000_000_000L);
        assertThat(data.createInt(300).asByte().result()).contains((byte) 44);
        assertThat(data.createInt(3).asDouble().result()).contains(3.0);
        assertThat(new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("1e400")).asDouble().result())
                .contains(Double.POSITIVE_INFINITY);
    }

    @ParameterizedTest
    @MethodSource("adapters")
    <T> void createdValues(DynamicOps<T> ops) {
        Dynamic<T> data = data(ops, SETTINGS);
        Dynamic<T> list = data.createList(Stream.of(data.createInt(1), data.createString("a")));

        assertThat(list.isList()).isTrue();
        assertThat(list.asListStream().result().orElseThrow()).hasSize(2);
        assertThat(data.empty().isMap()).isFalse();
        assertThat(data.convert(GsonOps.INSTANCE).get("theme").asString().result()).contains("dark");
        assertThat(data.map(value -> ops.emptyMap())).isEqualTo(data.emptyMap());
    }

    @ParameterizedTest
    @MethodSource("adapters")
    <T> void mergingInTheOps(DynamicOps<T> ops) {
        T one = ops.createInt(1);
        T list = ops.createList(Stream.of(one));
        T map = ops.set(ops.emptyMap(), "a", one);

        assertThat(ops.mergeToList(ops.emptyList(), one).result()).contains(list);
        assertThat(ops.mergeToMap(ops.emptyMap(), ops.createString("a"), one).result()).contains(map);
        assertThat(ops.mergeToMap(map, map).result()).contains(map);
        assertThat(ops.mergeToList(ops.empty(), one).result()).contains(list);
        assertThat(ops.mergeToMap(ops.empty(), ops.createString("a"), one).result()).contains(map);
        assertThat(ops.mergeToMap(ops.empty(), map).result()).contains(map);
        assertThat(ops.mergeToMap(map, ops.empty()).result()).contains(map);
        assertError(ops.mergeToList(one, one));
        assertError(ops.mergeToMap(one, ops.createString("a"), one));
        assertError(ops.mergeToMap(one, map));
        assertError(ops.mergeToMap(map, one, one));
        assertError(ops.mergeToMap(map, one));
    }

    @Test
    void valuesOfTwoAdaptersDoNotMix() {
        @SuppressWarnings({"unchecked", "rawtypes"})
        Dynamic<Object> foreign = new Dynamic(SnakeYamlOps.INSTANCE, "x");
        Dynamic<Object> settings = new Dynamic<>(JavaOps.INSTANCE, JavaOps.INSTANCE.emptyMap());

        assertThatThrownBy(() -> settings.set("a", foreign))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("DynamicOps mismatch");
    }

    private static void assertError(DataResult<?> result) {
        assertThat(result.isError()).isTrue();
        assertThat(result.error().orElseThrow()).isNotBlank();
    }

    private static <T> List<String> names(Dynamic<T> data) {
        return data.asMapStream().result().orElseThrow()
                .map(field -> field.first().asString().result().orElseThrow()).toList();
    }

    private static <T> Dynamic<T> data(DynamicOps<T> ops, String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)).convert(ops);
    }
}
