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
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Copies and converts data that holds one value in many places, for every kind of value that SnakeYAML, Jackson and
 * Gson produce. A value that is no list, map or set is made once and shared by all its places, so it is accepted
 * however long it is and however often it occurs, and the copy fits into a small heap. A list, map or set is copied
 * once within SnakeYAML, and once per place within {@code MAX_REPEATED_VALUES} into Gson and Jackson. The text of a
 * map key that is a list is made at each place and counts against {@code MAX_KEY_TEXT}, so a key that is a list of
 * many long values is refused.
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

    private static final String VALUES = "as values";

    private static final String KEY_LIST = "in a key that is a list";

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
     * The kinds of SnakeYAML: name, value, whether its text is long, whether it is a collection, references.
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
                // A key that is a list writes a binary value as its Base64 text
                kind("!!binary with 1000 bytes", () -> yaml("!!binary "
                        + Base64.getEncoder().encodeToString(new byte[1_000])), true, MANY),
                kind("!!binary with 30 bytes", () -> yaml("!!binary "
                        + Base64.getEncoder().encodeToString(new byte[30])), false, MANY),
                kind("!!timestamp (Date)", () -> yaml("2001-12-14t21:59:43.10-05:00"), false, MANY),
                kind("!!bool", () -> yaml("true"), false, MANY),
                kind("!!null", () -> yaml("~"), false, MANY),
                collection("!!set with 20 entries", () -> yaml("!!set {" + entries(20, "") + "}"), MANY),
                collection("!!omap with 20 entries", () -> yaml("!!omap [" + entries(20, ": 1") + "]"), MANY),
                collection("!!pairs with a number of 1000 digits", () -> yaml("!!pairs [k: " + DIGITS + "]"), SOME),
                kind("BigDecimal with 1000 digits", () -> new BigDecimal(DIGITS + ".5"), true, MANY),
                kind("BigDecimal with 1000 digits and exponent", () -> new BigDecimal(new BigInteger(DIGITS), -50),
                        true, MANY),
                kind("Float", () -> 1.5f, false, MANY),
                kind("Character", () -> 'c', false, MANY),
                kind("UUID", UUID::randomUUID, false, MANY),
                kind("enum", () -> Weekday.MONDAY, false, MANY));
    }

    private static Arguments kind(final String name, final Supplier<Object> value, final boolean longText,
                                  final int references) {
        return Arguments.of(name, value, longText, false, references);
    }

    private static Arguments collection(final String name, final Supplier<Object> value, final int references) {
        return Arguments.of(name, value, true, true, references);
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
        places.put(VALUES, a -> asValues(a[0], (int) a[1]));
        places.put(KEY_LIST, a -> asKeyList(a[0], (int) a[1]));
        places.put("as keys of many maps", a -> asKeys(a[0], (int) a[1]));
        for (final Map.Entry<String, Function<Object[], Object>> place : places.entrySet()) {
            for (final Arguments kind : kinds) {
                final Object[] k = kind.get();
                final boolean longText = (boolean) k[2];
                final boolean collection = (boolean) k[3];
                // A collection is copied once for all its places; only its text as a key is made at each place
                final boolean refused = collection && !place.getKey().equals(VALUES)
                        || longText && place.getKey().equals(KEY_LIST);
                all.add(Arguments.of(k[0] + " " + place.getKey(), k[1], refused, k[4], place.getValue(),
                        place.getKey().equals(VALUES)));
            }
        }
        return all.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("snakeYamlPlaces")
    @DisplayName("SnakeYAML: wrap, unwrap and a conversion share a value in many places, and refuse long key texts")
    void snakeYaml(final String name, final Supplier<Object> kind, final boolean refused, final int references,
                   final Function<Object[], Object> place, final boolean shared) {
        final Object value = kind.get();
        final Object data = place.apply(new Object[]{value, references});

        if (refused) {
            assertThatThrownBy(() -> SnakeYamlOps.wrap(data)).as("wrap").isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> SnakeYamlOps.unwrap(data)).as("unwrap")
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, data)).as("conversion")
                    .isInstanceOf(IllegalArgumentException.class);
        } else {
            final Object wrapped = SnakeYamlOps.wrap(data);
            // A date and a short binary value are copied at each place, every other value is shared
            if (shared && !(value instanceof Date) && !(value instanceof byte[] bytes && bytes.length < 48)) {
                final Set<Object> distinct = Collections.newSetFromMap(new IdentityHashMap<>());
                distinct.addAll((List<?>) ((Map<?, ?>) wrapped).get("b"));
                assertThat(distinct).as("distinct objects in the places of the value").hasSize(1);
            }
            assertThat(SnakeYamlOps.unwrap(data)).as("unwrap").isNotNull();
            try {
                assertThat(GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, wrapped)).as("conversion").isNotNull();
            } catch (final IllegalArgumentException e) {
                // Some kinds, such as a UUID, have no counterpart in JSON; but no limit may be reached
                assertThat(e.getMessage()).as("conversion").doesNotContain("more than");
            }
        }
    }

    /**
     * The value nodes of Jackson: name, node.
     */
    static Stream<Arguments> jacksonKinds() {
        return Stream.of(
                Arguments.of("TextNode with 1000 characters", NODES.textNode("x".repeat(1_000))),
                Arguments.of("TextNode with 10 characters", NODES.textNode("abcdefghij")),
                Arguments.of("BigIntegerNode with 1000 digits", NODES.numberNode(new BigInteger(DIGITS))),
                Arguments.of("DecimalNode with 1000 digits", NODES.numberNode(new BigDecimal(DIGITS + ".5"))),
                Arguments.of("BinaryNode with 1000 bytes", NODES.binaryNode(new byte[1_000])),
                Arguments.of("LongNode", NODES.numberNode(1234567890123456789L)),
                Arguments.of("DoubleNode", NODES.numberNode(1.5)),
                Arguments.of("BooleanNode", NODES.booleanNode(true)),
                Arguments.of("NullNode", NODES.nullNode()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("jacksonKinds")
    @DisplayName("Jackson: conversions and copies accept a value node in many places")
    void jackson(final String name, final JsonNode node) {
        final ArrayNode data = NODES.arrayNode();
        for (int i = 0; i < MANY; i++) {
            data.add(node);
        }

        assertThat(GsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, data).getAsJsonArray()).hasSize(MANY);
        assertThat((List<?>) SnakeYamlOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, data)).hasSize(MANY);
        assertThat(JacksonJsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, data)).hasSize(MANY);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("gsonKinds")
    @DisplayName("Gson: conversions and copies accept a primitive in many places")
    void gson(final String name, final JsonElement element) {
        final JsonArray data = new JsonArray();
        for (int i = 0; i < MANY; i++) {
            data.add(element);
        }

        assertThat(JacksonJsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, data)).hasSize(MANY);
        assertThat((List<?>) SnakeYamlOps.INSTANCE.convertTo(GsonOps.INSTANCE, data)).hasSize(MANY);
        assertThat(GsonOps.INSTANCE.convertTo(GsonOps.INSTANCE, data).getAsJsonArray()).hasSize(MANY);
    }

    static Stream<Arguments> gsonKinds() {
        return Stream.of(
                Arguments.of("string with 1000 characters", new JsonPrimitive("x".repeat(1_000))),
                Arguments.of("string with 10 characters", new JsonPrimitive("abcdefghij")),
                Arguments.of("BigInteger with 1000 digits", new JsonPrimitive(new BigInteger(DIGITS))),
                Arguments.of("number as read, with 1000 digits", new JsonPrimitive(new LazilyParsedNumber(DIGITS))),
                Arguments.of("int", new JsonPrimitive(12345)),
                Arguments.of("boolean", new JsonPrimitive(true)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("keyHolders")
    @DisplayName("an object with a long key in many places is accepted by conversions and copies")
    void longKeys(final String name, final Object data, final Function<Object, Object> operation) {
        assertThat(operation.apply(data)).isNotNull();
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
