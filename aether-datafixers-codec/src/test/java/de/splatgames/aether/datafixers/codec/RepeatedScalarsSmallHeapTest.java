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
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.internal.LazilyParsedNumber;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Copies and converts data that holds one value in many places, for every kind of value that SnakeYAML, Jackson and
 * Gson produce. A value whose text has at least {@code MIN_COUNTED_TEXT} characters counts at each later place against
 * {@code MAX_REPEATED_TEXT}, so that the data is refused before a writer repeats the text; a shorter value is
 * accepted. Values that are lists, maps or sets count against {@code MAX_REPEATED_VALUES}.
 *
 * <p>The kinds of SnakeYAML are those of its {@code SafeConstructor} (null, bool, int as {@code Integer}, {@code Long}
 * or {@code BigInteger}, float, binary, timestamp, str, set, omap, pairs, seq, map) and the values that its
 * {@code Constructor} makes for Java types ({@code BigDecimal}, {@code Character}, {@code UUID}, enums, other
 * objects). The kinds of Jackson are its value nodes, those of Gson its primitives.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Values that occur in many places, of every kind")
class RepeatedScalarsSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    /** References to a value that is no collection. */
    private static final int MANY = 200_000;

    /** References to a list or map, fewer than MAX_REPEATED_VALUES. */
    private static final int SOME = 50_000;

    private static final String DIGITS = "1" + "2".repeat(999);

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    enum Weekday { MONDAY }

    /** An object of a class that no adapter knows, as a custom constructor of SnakeYAML makes it. */
    record Custom(int id) {
    }

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    /**
     * Loads the value of the key a from YAML, as SnakeYAML makes it.
     */
    private static Object yaml(final String scalar) {
        final Map<?, ?> loaded = new Yaml().load("a: &a " + scalar + "\n");
        return loaded.get("a");
    }

    /**
     * The kinds of SnakeYAML: name, value, whether it is refused in many places, references.
     */
    static Stream<Arguments> snakeYamlKinds() {
        return Stream.of(
                kind("!!int with 1000 digits (BigInteger)", () -> yaml(DIGITS), true, MANY),
                kind("!!int with 5 digits (Integer)", () -> yaml("12345"), false, MANY),
                kind("!!int with 19 digits (Long)", () -> yaml("1234567890123456789"), false, MANY),
                kind("!!float with 1000 digits (Double)", () -> yaml("1." + DIGITS), false, MANY),
                kind("!!float .inf (Double)", () -> yaml(".inf"), false, MANY),
                kind("!!str with 1000 characters", () -> yaml("x".repeat(1_000)), true, MANY),
                kind("!!str with 10 characters", () -> yaml("abcdefghij"), false, MANY),
                kind("!!binary with 1000 bytes", () -> yaml("!!binary "
                        + Base64.getEncoder().encodeToString(new byte[1_000])), true, MANY),
                kind("!!binary with 30 bytes", () -> yaml("!!binary "
                        + Base64.getEncoder().encodeToString(new byte[30])), false, MANY),
                kind("!!timestamp (Date)", () -> yaml("2001-12-14t21:59:43.10-05:00"), false, MANY),
                kind("!!bool", () -> yaml("true"), false, MANY),
                kind("!!null", () -> yaml("~"), false, MANY),
                kind("!!set with 20 entries", () -> yaml("!!set {" + entries(20, "") + "}"), true, MANY),
                kind("!!omap with 20 entries", () -> yaml("!!omap [" + entries(20, ": 1") + "]"), true, MANY),
                kind("!!pairs with a number of 1000 digits", () -> yaml("!!pairs [k: " + DIGITS + "]"), true, SOME),
                kind("BigDecimal with 1000 digits", () -> new BigDecimal(DIGITS + ".5"), true, MANY),
                kind("BigDecimal with 1000 digits and exponent", () -> new BigDecimal(new BigInteger(DIGITS), -50),
                        true, MANY),
                kind("Float", () -> 1.5f, false, MANY),
                kind("Character", () -> 'c', false, MANY),
                kind("UUID", UUID::randomUUID, false, MANY),
                kind("enum", () -> Weekday.MONDAY, false, MANY));
    }

    private static Arguments kind(final String name, final Supplier<Object> value, final boolean refused,
                                  final int references) {
        return Arguments.of(name, value, refused, references);
    }

    private static String entries(final int count, final String suffix) {
        final List<String> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            entries.add("e" + i + suffix);
        }
        return String.join(", ", entries);
    }

    /** {b: [value, value, ...]} */
    private static Object asValues(final Object value, final int references) {
        final Map<Object, Object> root = new LinkedHashMap<>();
        root.put("a", value);
        root.put("b", new ArrayList<>(Collections.nCopies(references, value)));
        return root;
    }

    /** {m: {[value, value, ...]: 1}} */
    private static Object asKeyList(final Object value, final int references) {
        final Map<Object, Object> inner = new LinkedHashMap<>();
        inner.put(new ArrayList<>(Collections.nCopies(references, value)), 1);
        final Map<Object, Object> root = new LinkedHashMap<>();
        root.put("a", value);
        root.put("m", inner);
        return root;
    }

    /** [{value: 0}, {value: 1}, ...] */
    private static Object asKeys(final Object value, final int references) {
        final List<Object> list = new ArrayList<>(references);
        for (int i = 0; i < references; i++) {
            final Map<Object, Object> map = new LinkedHashMap<>();
            map.put(value, i);
            list.add(map);
        }
        return list;
    }

    static Stream<Arguments> snakeYamlPlaces() {
        final List<Arguments> all = new ArrayList<>();
        final List<Arguments> kinds = snakeYamlKinds().toList();
        final Map<String, Function<Object[], Object>> places = new LinkedHashMap<>();
        places.put("as values", a -> asValues(a[0], (int) a[1]));
        places.put("in a key that is a list", a -> asKeyList(a[0], (int) a[1]));
        places.put("as keys of many maps", a -> asKeys(a[0], (int) a[1]));
        for (final Map.Entry<String, Function<Object[], Object>> place : places.entrySet()) {
            for (final Arguments kind : kinds) {
                final Object[] k = kind.get();
                all.add(Arguments.of(k[0] + " " + place.getKey(), k[1], k[2], k[3], place.getValue()));
            }
        }
        return all.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("snakeYamlPlaces")
    @DisplayName("SnakeYAML: wrap, unwrap and a conversion refuse a long value in many places and accept a short one")
    void snakeYaml(final String name, final Supplier<Object> kind, final boolean refused, final int references,
                   final Function<Object[], Object> place) {
        final Object data = place.apply(new Object[]{kind.get(), references});

        if (refused) {
            assertThatThrownBy(() -> SnakeYamlOps.wrap(data)).as("wrap").isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(data)).as("unwrap")
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, data)).as("conversion")
                    .isInstanceOf(IllegalArgumentException.class);
        } else {
            final Object wrapped = SnakeYamlOps.wrap(data);
            assertThat(SnakeYamlOps.unwrap(data)).as("unwrap").isNotNull();
            try {
                assertThat(GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped)).as("conversion").isNotNull();
            } catch (final IllegalArgumentException e) {
                // Some kinds, such as a UUID, have no counterpart in JSON; but no limit may be reached
                assertThat(e.getMessage()).as("conversion").doesNotContain("repeat more than");
            }
        }
    }

    /**
     * The value nodes of Jackson: name, node, whether it is refused in many places by a conversion and by a copy.
     */
    static Stream<Arguments> jacksonKinds() {
        return Stream.of(
                Arguments.of("TextNode with 1000 characters", NODES.textNode("x".repeat(1_000)), true, true),
                Arguments.of("TextNode with 10 characters", NODES.textNode("abcdefghij"), false, false),
                Arguments.of("BigIntegerNode with 1000 digits", NODES.numberNode(new BigInteger(DIGITS)), true, true),
                Arguments.of("DecimalNode with 1000 digits", NODES.numberNode(new BigDecimal(DIGITS + ".5")), true,
                        true),
                Arguments.of("BinaryNode with 1000 bytes", NODES.binaryNode(new byte[1_000]), true, true),
                Arguments.of("LongNode", NODES.numberNode(1234567890123456789L), false, false),
                Arguments.of("DoubleNode", NODES.numberNode(1.5), false, false),
                Arguments.of("BooleanNode", NODES.booleanNode(true), false, false),
                Arguments.of("NullNode", NODES.nullNode(), false, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("jacksonKinds")
    @DisplayName("Jackson: conversions and copies refuse a long value node in many places and accept a short one")
    void jackson(final String name, final JsonNode node, final boolean refusedByConversion,
                 final boolean refusedByCopy) {
        final ArrayNode data = NODES.arrayNode();
        for (int i = 0; i < MANY; i++) {
            data.add(node);
        }

        check(refusedByConversion, () -> GsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, data));
        check(refusedByConversion, () -> SnakeYamlOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, data));
        check(refusedByCopy, () -> JacksonJsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, data));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("gsonKinds")
    @DisplayName("Gson: conversions and copies refuse a long primitive in many places and accept a short one")
    void gson(final String name, final JsonElement element, final boolean refused) {
        final JsonArray data = new JsonArray();
        for (int i = 0; i < MANY; i++) {
            data.add(element);
        }

        check(refused, () -> JacksonJsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, data));
        check(refused, () -> SnakeYamlOps.INSTANCE.convertTo(GsonOps.INSTANCE, data));
        check(refused, () -> GsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, data));
    }

    static Stream<Arguments> gsonKinds() {
        return Stream.of(
                Arguments.of("string with 1000 characters", new JsonPrimitive("x".repeat(1_000)), true),
                Arguments.of("string with 10 characters", new JsonPrimitive("abcdefghij"), false),
                Arguments.of("BigInteger with 1000 digits", new JsonPrimitive(new BigInteger(DIGITS)), true),
                Arguments.of("number as read, with 1000 digits", new JsonPrimitive(new LazilyParsedNumber(DIGITS)),
                        true),
                Arguments.of("int", new JsonPrimitive(12345), false),
                Arguments.of("boolean", new JsonPrimitive(true), false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("keyHolders")
    @DisplayName("an object with a long key in many places is refused by conversions and copies")
    void longKeys(final String name, final Object data, final Function<Object, Object> operation) {
        assertThatThrownBy(() -> operation.apply(data)).isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> keyHolders() {
        final String key = "k".repeat(1_000);
        final ObjectNode jacksonObject = NODES.objectNode();
        jacksonObject.put(key, 1);
        final ArrayNode jackson = NODES.arrayNode();
        final JsonObject gsonObject = new JsonObject();
        gsonObject.addProperty(key, 1);
        final JsonArray gson = new JsonArray();
        for (int i = 0; i < SOME; i++) {
            jackson.add(jacksonObject);
            gson.add(gsonObject);
        }
        return Stream.of(
                Arguments.of("Jackson to Gson", jackson,
                        (Function<Object, Object>) d -> GsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE,
                                (JsonNode) d)),
                Arguments.of("Jackson copy", jackson,
                        (Function<Object, Object>) d -> JacksonJsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE,
                                (JsonNode) d)),
                Arguments.of("Gson to Jackson", gson,
                        (Function<Object, Object>) d -> JacksonJsonOps.INSTANCE.convertTo(GsonOps.INSTANCE,
                                (JsonElement) d)),
                Arguments.of("Gson copy", gson,
                        (Function<Object, Object>) d -> GsonOps.INSTANCE.convertTo(GsonOps.INSTANCE,
                                (JsonElement) d)));
    }

    private static void check(final boolean refused, final Supplier<Object> operation) {
        if (refused) {
            assertThatThrownBy(operation::get).isInstanceOf(IllegalArgumentException.class);
        } else {
            assertThat(operation.get()).isNotNull();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("customObjects")
    @DisplayName("an object of an unknown class passes wrap unchanged, and a conversion refuses it")
    void unknownClass(final String name, final Object data) {
        final Object wrapped = SnakeYamlOps.wrap(data);

        assertThat(((List<?>) ((Map<?, ?>) wrapped).get("b")).get(0)).isInstanceOf(Custom.class);
        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> customObjects() {
        return Stream.of(Arguments.of("custom object as values", asValues(new Custom(1), MANY)));
    }
}
