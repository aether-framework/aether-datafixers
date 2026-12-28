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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the same cases over all six {@link DynamicOps} implementations, so that they behave the same wherever the
 * format allows it.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("All formats")
class AllFormatsTest {

    static Stream<DynamicOps<?>> allOps() {
        return Stream.concat(Stream.of(GsonOps.INSTANCE), opsWithNumberClasses());
    }

    static Stream<DynamicOps<?>> opsWithNumberClasses() {
        return Stream.concat(opsWithNull().skip(1), Stream.of(JacksonTomlOps.INSTANCE));
    }

    static Stream<DynamicOps<?>> opsWithNull() {
        return Stream.of(GsonOps.INSTANCE, JacksonJsonOps.INSTANCE, JacksonYamlOps.INSTANCE, JacksonXmlOps.INSTANCE,
                SnakeYamlOps.INSTANCE);
    }

    // ==================== Numbers ====================

    @ParameterizedTest
    @MethodSource("opsWithNumberClasses")
    @DisplayName("numbers of parsed Gson data keep their value and get a standard class")
    <T> void gsonNumbersKeepTheirValue(final DynamicOps<T> ops) {
        final T converted = ops.convertTo(GsonOps.INSTANCE, JsonParser.parseString("""
                {"int": 1, "id": 9007199254740993, "big": 123456789012345678901234567890, "negative": -7,
                 "one": 1.0, "half": 1.5, "exponent": 1e3, "long": 0.1234567890123456789012345}"""));

        assertThat(number(ops, converted, "int")).isEqualTo(1);
        assertThat(number(ops, converted, "id")).isEqualTo(9007199254740993L);
        assertThat(number(ops, converted, "big")).isEqualTo(new BigInteger("123456789012345678901234567890"));
        assertThat(number(ops, converted, "negative")).isEqualTo(-7);
        assertThat(number(ops, converted, "one")).isEqualTo(1.0d);
        assertThat(number(ops, converted, "half")).isEqualTo(1.5d);
        assertThat(number(ops, converted, "exponent")).isEqualTo(1000.0d);
        assertThat(number(ops, converted, "long")).isEqualTo(new BigDecimal("0.1234567890123456789012345"));
    }

    @ParameterizedTest
    @MethodSource("opsWithNumberClasses")
    @DisplayName("a decimal beyond the range of double stays a decimal")
    <T> void decimalBeyondDoubleStaysADecimal(final DynamicOps<T> ops) {
        final T converted = ops.convertTo(GsonOps.INSTANCE, JsonParser.parseString("[1e400, 1e-400]"));

        assertThat(ops.getList(converted).result().orElseThrow().map(value -> ops.getNumberValue(value).result().orElseThrow()))
                .containsExactly(new BigDecimal("1e400"), new BigDecimal("1e-400"));
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("createNumeric() keeps BigInteger, BigDecimal and other number classes")
    <T> void createNumericKeepsTheValue(final DynamicOps<T> ops) {
        final BigInteger integer = new BigInteger("123456789012345678901234567890");
        final BigDecimal decimal = new BigDecimal("0.1234567890123456789012345");

        assertThat(ops.getNumberValue(ops.createNumeric(integer)).result()).contains(integer);
        assertThat(ops.getNumberValue(ops.createNumeric(decimal)).result()).contains(decimal);
        assertThat(ops.getNumberValue(ops.createNumeric(new BigDecimal("1.10"))).result())
                .contains(new BigDecimal("1.10"));
        assertThat(ops.getNumberValue(ops.createNumeric(new AtomicLong(9007199254740993L))).result().orElseThrow())
                .hasToString("9007199254740993");
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("numbers keep value and class through every other format")
    <T> void numbersSurviveEveryOtherFormat(final DynamicOps<T> ops) {
        allOps().forEach(other -> numbersSurvive(ops, other));
    }

    private static <T, U> void numbersSurvive(final DynamicOps<T> ops, final DynamicOps<U> other) {
        for (final Number number : List.of(5, 3000000000L, 1.0d, 0.5f, (short) 3,
                new BigInteger("123456789012345678901234567890"), new BigDecimal("0.1234567890123456789012345"))) {
            final T back = ops.convertTo(other, other.convertTo(ops, ops.createNumeric(number)));

            assertThat(ops.getNumberValue(back).result()).as("%s via %s", ops, other).contains(number);
        }
    }

    @ParameterizedTest
    @MethodSource("opsWithNumberClasses")
    @DisplayName("an exponent that no decimal can hold is an error, never infinity or zero")
    <T> void hugeExponentIsAnError(final DynamicOps<T> ops) {
        for (final String number : List.of("1e99999999999", "-1.5e99999999999", "1e-99999999999")) {
            assertThatThrownBy(() -> ops.convertTo(GsonOps.INSTANCE, JsonParser.parseString(number))).as(number)
                    .isInstanceOf(NumberFormatException.class);
        }
    }

    @ParameterizedTest
    @MethodSource("opsWithNumberClasses")
    @DisplayName("a negative zero of parsed Gson data keeps its sign")
    <T> void negativeZeroKeepsItsSign(final DynamicOps<T> ops) {
        for (final String number : List.of("-0.0", "-0e0")) {
            final T converted = ops.convertTo(GsonOps.INSTANCE, JsonParser.parseString(number));

            assertThat(ops.getNumberValue(converted).result()).as(number).contains(-0.0d);
        }
    }

    @Test
    @DisplayName("Dynamic returns an error for a Gson number that Java cannot convert")
    void dynamicReturnsAnErrorForAHugeExponent() {
        for (final String number : List.of("1e20000", "1e99999999999")) {
            final Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(number));

            for (final DataResult<? extends Number> result : List.of(dynamic.asInt(), dynamic.asLong(),
                    dynamic.asByte(), dynamic.asShort())) {
                assertThat(result.error()).as(number).contains("Number cannot be converted");
            }
            assertThat(dynamic.asNumber().isSuccess()).isTrue();
            assertThat(dynamic.asDouble().result()).contains(Double.POSITIVE_INFINITY);
            assertThat(dynamic.asFloat().result()).contains(Float.POSITIVE_INFINITY);
        }
    }

    @Test
    @DisplayName("the codecs of whole numbers return an error without the digits for a Gson number with a huge exponent")
    void integerCodecsReturnAnErrorForAHugeExponent() {
        for (final String number : List.of("1e10000", "-1e10000", "1e99999999999")) {
            final JsonElement input = JsonParser.parseString(number);

            for (final Codec<?> codec : List.of(Codecs.INT, Codecs.LONG, Codecs.SHORT, Codecs.BYTE)) {
                final DataResult<?> result = codec.decode(GsonOps.INSTANCE, input);
                assertThat(result.error()).as(number).isPresent();
                assertThat(result.error().orElseThrow()).as(number).doesNotContain("e1", "10000", "99999");
            }
        }
    }

    // ==================== Same format ====================

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("convertTo() with the same ops is an equal, independent copy")
    <T> void sameOpsCopy(final DynamicOps<T> ops) {
        final T inner = ops.set(ops.emptyMap(), "width", ops.createInt(800));
        final T data = ops.set(ops.emptyMap(), "window", inner);

        final T copy = ops.convertTo(ops, data);

        assertThat(copy).isEqualTo(data).isNotSameAs(data);
        assertThat(ops.get(copy, "window")).isNotSameAs(ops.get(data, "window"));
    }

    // ==================== Values without a counterpart ====================

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("dates, binary values and sets of SnakeYAML are converted, not lost")
    <T> void snakeYamlValuesAreConverted(final DynamicOps<T> ops) {
        if (ops == SnakeYamlOps.INSTANCE) {
            return; // same format, see SnakeYamlOpsTest
        }
        final Object yaml = SnakeYamlOps.wrap(new Yaml().load("""
                day: 2024-01-02
                time: 2024-01-02T03:04:05Z
                icon: !!binary aGk=
                tags: !!set {a, b}
                """));

        final T converted = ops.convertTo(SnakeYamlOps.INSTANCE, yaml);

        assertThat(text(ops, converted, "day")).isEqualTo("2024-01-02");
        assertThat(text(ops, converted, "time")).isEqualTo("2024-01-02T03:04:05Z");
        assertThat(text(ops, converted, "icon")).isEqualTo("aGk=");
        assertThat(ops.getList(field(ops, converted, "tags")).result().orElseThrow()
                .map(value -> ops.getStringValue(value).result().orElseThrow())).containsExactly("a", "b");
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("binary values of Jackson are converted, not lost")
    <T> void jacksonBinaryIsConverted(final DynamicOps<T> ops) {
        final JsonNode jackson = JacksonJsonOps.INSTANCE.mapper().createObjectNode().put("icon", new byte[]{1, 2});

        assertThat(text(ops, ops.convertTo(JacksonJsonOps.INSTANCE, jackson), "icon")).isEqualTo("AQI=");
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("an unknown value makes convertTo() fail with its class name")
    <T> void unknownValueFails(final DynamicOps<T> ops) {
        if (ops != SnakeYamlOps.INSTANCE) {
            assertThatThrownBy(() -> ops.convertTo(SnakeYamlOps.INSTANCE, Map.of("day", LocalDate.EPOCH)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("java.time.LocalDate");
        }
        if (ops != JacksonJsonOps.INSTANCE) {
            final ObjectNode node = JacksonJsonOps.INSTANCE.mapper().createObjectNode().putPOJO("day", new Date(0L));
            assertThatThrownBy(() -> ops.convertTo(JacksonJsonOps.INSTANCE, node))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("POJONode");
        }
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("null and a missing Jackson node become the null of the format")
    <T> void nullBecomesNull(final DynamicOps<T> ops) {
        allOps().forEach(other -> assertThat(convertedNull(ops, other)).isEqualTo(ops.empty()));

        assertThat(ops.convertTo(JacksonYamlOps.INSTANCE, MissingNode.getInstance())).isEqualTo(ops.empty());
    }

    private static <T, U> T convertedNull(final DynamicOps<T> ops, final DynamicOps<U> other) {
        return ops.convertTo(other, other.empty());
    }

    @ParameterizedTest
    @MethodSource("opsWithNull")
    @DisplayName("null in an object and in a list stays where it is")
    <T> void nullStaysInPlace(final DynamicOps<T> ops) {
        final JsonElement json = JsonParser.parseString("{\"a\":null,\"list\":[1,null,2]}");

        final T converted = ops.convertTo(GsonOps.INSTANCE, json);

        assertThat(GsonOps.INSTANCE.convertTo(ops, converted)).isEqualTo(json);
        assertThat(ops.has(converted, "a")).isTrue();
    }

    // ==================== Messages ====================

    static Stream<DynamicOps<JsonNode>> jacksonOps() {
        return Stream.of(JacksonJsonOps.INSTANCE, JacksonYamlOps.INSTANCE, JacksonXmlOps.INSTANCE,
                JacksonTomlOps.INSTANCE);
    }

    @ParameterizedTest
    @MethodSource("jacksonOps")
    @DisplayName("a Java object that Jackson cannot print gives an error and no exception")
    void unprintableJavaObject(final DynamicOps<JsonNode> ops) {
        final JsonNode day = JsonNodeFactory.instance.pojoNode(LocalDate.EPOCH);
        final JsonNode object = JsonNodeFactory.instance.objectNode().set("day", day);
        final JsonNode list = JsonNodeFactory.instance.arrayNode().add(day);
        final JsonNode text = ops.createString("a");

        assertThat(List.of(ops.getStringValue(day), ops.getNumberValue(day), ops.getBooleanValue(day),
                ops.getList(day), ops.getMapEntries(day), ops.mergeToList(day, text), ops.mergeToMap(day, text, text),
                ops.mergeToMap(ops.emptyMap(), day, text), ops.mergeToMap(day, object), ops.mergeToMap(object, day)))
                .allSatisfy(result -> assertThat(result.error().orElseThrow())
                        .endsWith(": pojo"));
        assertThat(ops.getBooleanValue(object).isError()).isTrue();
        assertThat(ops.getBooleanValue(list).isError()).isTrue();
        assertThat(ops.getBooleanValue(text).error()).contains("Not a boolean: string");
    }

    @ParameterizedTest
    @MethodSource("jacksonOps")
    @DisplayName("codecs and types report a Java object that Jackson cannot print as an error")
    void unprintableJavaObjectInACodec(final DynamicOps<JsonNode> ops) {
        final JsonNode day = JsonNodeFactory.instance.pojoNode(LocalDate.EPOCH);
        final Dynamic<JsonNode> data = new Dynamic<>(ops, day);
        final Type<Integer> field = Type.field("a", Type.INT);

        assertThat(field.read(data).isError()).isTrue();
        assertThat(field.codec().encode(1, ops, day).isError()).isTrue();
        assertThat(Type.product(Type.PASSTHROUGH, Type.INT).write(Pair.of(data, 1), ops).isError()).isTrue();
        assertThat(Type.taggedChoice("kind", Map.of("k", Type.PASSTHROUGH)).write(Pair.of("k", data), ops).isError())
                .isTrue();
    }

    // ==================== Merging ====================

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("empty() counts as an empty list or object when merging")
    <T> void emptyCountsAsEmptyContainer(final DynamicOps<T> ops) {
        final T one = ops.createInt(1);
        final T map = ops.set(ops.emptyMap(), "a", one);

        assertThat(ops.mergeToList(ops.empty(), one).result()).contains(ops.createList(Stream.of(one)));
        assertThat(ops.mergeToMap(ops.empty(), ops.createString("a"), one).result()).contains(map);
        assertThat(ops.mergeToMap(ops.empty(), map).result()).contains(map);
        assertThat(ops.mergeToMap(map, ops.empty()).result()).contains(map);
        assertThat(ops.mergeToMap(ops.empty(), ops.empty()).result()).contains(ops.emptyMap());
    }

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("a list takes values of different types")
    <T> void listTakesValuesOfDifferentTypes(final DynamicOps<T> ops) {
        final T list = ops.createList(Stream.of(ops.createInt(1)));

        final T mixed = ops.mergeToList(list, ops.createString("a")).result().orElseThrow();

        assertThat(mixed).isEqualTo(ops.createList(Stream.of(ops.createInt(1), ops.createString("a"))));
    }

    // ==================== Copies ====================

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("set() and the merge methods copy the value they insert, list or object")
    <T> void insertedValuesAreCopied(final DynamicOps<T> ops) {
        final T object = ops.set(ops.emptyMap(), "width", ops.createInt(800));
        final T list = ops.createList(Stream.of(object));

        for (final T value : List.of(object, list)) {
            final T inMap = ops.createMap(Stream.of(Pair.of(ops.createString("window"), value)));

            assertCopied(ops.get(ops.set(ops.emptyMap(), "window", value), "window"), value);
            assertCopied(ops.get(ops.set(ops.createInt(1), "window", value), "window"), value);
            assertCopied(ops.get(ops.mergeToMap(ops.emptyMap(), ops.createString("window"), value)
                    .result().orElseThrow(), "window"), value);
            assertCopied(ops.get(ops.mergeToMap(ops.emptyMap(), inMap).result().orElseThrow(), "window"), value);
            assertCopied(ops.getList(ops.mergeToList(ops.emptyList(), value).result().orElseThrow())
                    .result().orElseThrow().findFirst().orElseThrow(), value);
        }
        final T nested = ops.set(ops.emptyMap(), "list", list);
        assertThat(ops.getList(field(ops, nested, "list")).result().orElseThrow().findFirst().orElseThrow())
                .isEqualTo(object).isNotSameAs(object);
    }

    private static void assertCopied(final Object actual, final Object given) {
        assertThat(actual).isEqualTo(given).isNotSameAs(given);
    }

    // ==================== Examples of the class documentation ====================

    @Test
    @DisplayName("the examples of the class documentation work: read, change, convert")
    void documentedExamplesWork() throws Exception {
        final String json = "{\"player\":{\"name\":\"Alice\"}}";
        final JsonElement gson = JsonParser.parseString(json);
        final Object yaml = SnakeYamlOps.wrap(new Yaml().load("player: {name: Alice}"));

        documentedExample(GsonOps.INSTANCE, gson);
        documentedExample(JacksonJsonOps.INSTANCE, JacksonJsonOps.INSTANCE.mapper().readTree(json));
        documentedExample(JacksonYamlOps.INSTANCE, JacksonYamlOps.INSTANCE.mapper().readTree("player: {name: Alice}"));
        documentedExample(JacksonTomlOps.INSTANCE, JacksonTomlOps.INSTANCE.mapper().readTree("player.name = 'Alice'"));
        documentedExample(JacksonXmlOps.INSTANCE,
                JacksonXmlOps.INSTANCE.mapper().readTree("<game><player><name>Alice</name></player></game>"));
        documentedExample(SnakeYamlOps.INSTANCE, yaml);

        final JsonNode jacksonNode = JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, yaml);
        assertThat(jacksonNode).hasToString(json);
        final JsonElement back = GsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, jacksonNode);
        assertThat(back).isInstanceOf(JsonObject.class).isEqualTo(gson);
    }

    @Test
    @DisplayName("numbers in XML are text that the caller parses, and defaultUseWrapper does not change a list")
    void documentedXmlExamplesWork() throws Exception {
        final XmlMapper mapper = JacksonXmlOps.INSTANCE.mapper();
        final Dynamic<JsonNode> player = new Dynamic<>(JacksonXmlOps.INSTANCE,
                mapper.readTree("<player><score>100</score></player>"));
        final JsonNode list = mapper.createObjectNode().set("b", mapper.createArrayNode().add(1).add(2));

        final Optional<Integer> score = player.getOrEmpty("score").asString().result().map(Integer::parseInt);

        assertThat(score).contains(100);
        for (final boolean wrapper : new boolean[]{true, false}) {
            assertThat(XmlMapper.builder().defaultUseWrapper(wrapper).build().writeValueAsString(list))
                    .contains("<b>1</b><b>2</b>");
        }
    }

    private static <T> void documentedExample(final DynamicOps<T> ops, final T data) {
        final Dynamic<T> dynamic = new Dynamic<>(ops, data);

        final String name = dynamic.getOrEmpty("player").getOrEmpty("name").asString().result().orElse("unknown");
        final Dynamic<T> updated = dynamic.set("version", dynamic.createInt(2));

        assertThat(name).isEqualTo("Alice");
        assertThat(Codecs.STRING.parse(ops, dynamic.getOrEmpty("player").getOrEmpty("name").value()).result())
                .contains("Alice");
        assertThatThrownBy(() -> dynamic.getOrEmpty("id").asString().getOrThrow(IllegalStateException::new))
                .isInstanceOf(IllegalStateException.class);
        assertThat(dynamic.getOrEmpty("team").getOrEmpty("name").asString().result().orElse("unknown"))
                .isEqualTo("unknown");
        assertThat(updated.get("version")).isEqualTo(new Dynamic<>(ops, ops.createInt(2)));
        assertThat(dynamic.has("version")).isFalse();
    }

    // ==================== Helpers ====================

    private static <T> T field(final DynamicOps<T> ops, final T map, final String key) {
        final T value = ops.get(map, key);
        assertThat(value).as("field %s", key).isNotNull();
        return value;
    }

    private static <T> Number number(final DynamicOps<T> ops, final T map, final String key) {
        return ops.getNumberValue(field(ops, map, key)).result().orElseThrow();
    }

    private static <T> String text(final DynamicOps<T> ops, final T map, final String key) {
        final T value = field(ops, map, key);
        assertThat(ops.isString(value)).isTrue();
        return ops.getStringValue(value).result().orElseThrow();
    }

    // ==================== Lists as the root ====================

    @ParameterizedTest
    @MethodSource("allOps")
    @DisplayName("a rule copies the value that it puts into a list at the root")
    <T> void valueInRootListIsCopied(final DynamicOps<T> ops) {
        final T object = ops.set(ops.emptyMap(), "a", ops.createInt(1));
        final Dynamic<T> list = new Dynamic<>(ops, ops.createList(Stream.of(ops.createInt(0), ops.createInt(1))));
        final Dynamic<T> source = new Dynamic<>(ops, ops.createList(Stream.of(object, ops.createInt(1))));

        final TypeRewriteRule set = Rules.transformFieldAt(ops, "0", old -> new Dynamic<>(ops, object));
        assertThat(entries(set, list).get(0)).isEqualTo(object).isNotSameAs(object);

        final List<T> copied = entries(Rules.copyField(ops, "0", "1"), source);
        assertThat(copied.get(1)).isEqualTo(copied.get(0)).isNotSameAs(copied.get(0));
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> entries(final TypeRewriteRule rule, final Dynamic<T> list) {
        final Dynamic<T> result = (Dynamic<T>) rule.apply(new Typed<>(Type.PASSTHROUGH, list)).value();
        return list.ops().getList(result.value()).result().orElseThrow().toList();
    }
}
