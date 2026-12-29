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

package de.splatgames.aether.datafixers.codec.toml.jackson;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link JacksonTomlOps}.
 */
@DisplayName("JacksonTomlOps")
class JacksonTomlOpsTest {

    private final JacksonTomlOps ops = JacksonTomlOps.INSTANCE;
    private final JsonNodeFactory factory = JsonNodeFactory.instance;

    @Nested
    @DisplayName("Singleton Instance")
    class SingletonInstance {

        @Test
        @DisplayName("INSTANCE is not null")
        void instanceIsNotNull() {
            assertThat(JacksonTomlOps.INSTANCE).isNotNull();
        }

        @Test
        @DisplayName("INSTANCE is same reference")
        void instanceIsSameReference() {
            assertThat(JacksonTomlOps.INSTANCE).isSameAs(ops);
        }

        @Test
        @DisplayName("toString() returns JacksonTomlOps")
        void toStringReturnsJacksonTomlOps() {
            assertThat(ops.toString()).isEqualTo("JacksonTomlOps");
        }

        @Test
        @DisplayName("mapper() returns TomlMapper")
        void mapperReturnsTomlMapper() {
            assertThat(ops.mapper()).isNotNull();
            assertThat(ops.mapper()).isInstanceOf(TomlMapper.class);
        }
    }

    @Nested
    @DisplayName("Custom TomlMapper")
    class CustomTomlMapper {

        @Test
        @DisplayName("can create instance with custom TomlMapper")
        void canCreateInstanceWithCustomTomlMapper() {
            final TomlMapper customMapper = new TomlMapper();
            final JacksonTomlOps customOps = new JacksonTomlOps(customMapper);

            assertThat(customOps.mapper()).isSameAs(customMapper);
        }
    }

    @Nested
    @DisplayName("Empty Values")
    class EmptyValues {

        @Test
        @DisplayName("empty() returns NullNode")
        void emptyReturnsNullNode() {
            assertThat(ops.empty()).isEqualTo(NullNode.getInstance());
        }

        @Test
        @DisplayName("emptyList() returns empty ArrayNode")
        void emptyListReturnsEmptyArrayNode() {
            final JsonNode result = ops.emptyList();

            assertThat(result.isArray()).isTrue();
            assertThat(result.size()).isZero();
        }

        @Test
        @DisplayName("emptyMap() returns empty ObjectNode")
        void emptyMapReturnsEmptyObjectNode() {
            final JsonNode result = ops.emptyMap();

            assertThat(result.isObject()).isTrue();
            assertThat(result.size()).isZero();
        }
    }

    @Nested
    @DisplayName("Type Checks")
    class TypeChecks {

        @Test
        @DisplayName("isMap() returns true for ObjectNode")
        void isMapReturnsTrueForObjectNode() {
            assertThat(ops.isMap(factory.objectNode())).isTrue();
        }

        @Test
        @DisplayName("isMap() returns false for non-object")
        void isMapReturnsFalseForNonObject() {
            assertThat(ops.isMap(factory.arrayNode())).isFalse();
            assertThat(ops.isMap(TextNode.valueOf("test"))).isFalse();
            assertThat(ops.isMap(NullNode.getInstance())).isFalse();
        }

        @Test
        @DisplayName("isList() returns true for ArrayNode")
        void isListReturnsTrueForArrayNode() {
            assertThat(ops.isList(factory.arrayNode())).isTrue();
        }

        @Test
        @DisplayName("isList() returns false for non-array")
        void isListReturnsFalseForNonArray() {
            assertThat(ops.isList(factory.objectNode())).isFalse();
            assertThat(ops.isList(TextNode.valueOf("test"))).isFalse();
            assertThat(ops.isList(NullNode.getInstance())).isFalse();
        }

        @Test
        @DisplayName("isString() returns true for TextNode")
        void isStringReturnsTrueForTextNode() {
            assertThat(ops.isString(TextNode.valueOf("test"))).isTrue();
        }

        @Test
        @DisplayName("isString() returns false for non-text")
        void isStringReturnsFalseForNonText() {
            assertThat(ops.isString(IntNode.valueOf(42))).isFalse();
            assertThat(ops.isString(BooleanNode.TRUE)).isFalse();
            assertThat(ops.isString(factory.objectNode())).isFalse();
        }

        @Test
        @DisplayName("isNumber() returns true for numeric nodes")
        void isNumberReturnsTrueForNumericNodes() {
            assertThat(ops.isNumber(IntNode.valueOf(42))).isTrue();
            assertThat(ops.isNumber(DoubleNode.valueOf(3.14))).isTrue();
        }

        @Test
        @DisplayName("isNumber() returns false for non-number")
        void isNumberReturnsFalseForNonNumber() {
            assertThat(ops.isNumber(TextNode.valueOf("test"))).isFalse();
            assertThat(ops.isNumber(BooleanNode.TRUE)).isFalse();
            assertThat(ops.isNumber(factory.objectNode())).isFalse();
        }

        @Test
        @DisplayName("isBoolean() returns true for BooleanNode")
        void isBooleanReturnsTrueForBooleanNode() {
            assertThat(ops.isBoolean(BooleanNode.TRUE)).isTrue();
            assertThat(ops.isBoolean(BooleanNode.FALSE)).isTrue();
        }

        @Test
        @DisplayName("isBoolean() returns false for non-boolean")
        void isBooleanReturnsFalseForNonBoolean() {
            assertThat(ops.isBoolean(TextNode.valueOf("test"))).isFalse();
            assertThat(ops.isBoolean(IntNode.valueOf(42))).isFalse();
            assertThat(ops.isBoolean(factory.objectNode())).isFalse();
        }
    }

    @Nested
    @DisplayName("Primitive Creation")
    class PrimitiveCreation {

        @Test
        @DisplayName("createString() creates TextNode")
        void createStringCreatesTextNode() {
            final JsonNode result = ops.createString("hello");

            assertThat(result.isTextual()).isTrue();
            assertThat(result.asText()).isEqualTo("hello");
        }

        @Test
        @DisplayName("createInt() creates IntNode")
        void createIntCreatesIntNode() {
            final JsonNode result = ops.createInt(42);

            assertThat(result.isInt()).isTrue();
            assertThat(result.asInt()).isEqualTo(42);
        }

        @Test
        @DisplayName("createLong() creates LongNode")
        void createLongCreatesLongNode() {
            final JsonNode result = ops.createLong(Long.MAX_VALUE);

            assertThat(result.isLong()).isTrue();
            assertThat(result.asLong()).isEqualTo(Long.MAX_VALUE);
        }

        @Test
        @DisplayName("createFloat() creates FloatNode")
        void createFloatCreatesFloatNode() {
            final JsonNode result = ops.createFloat(3.14f);

            assertThat(result.isFloat()).isTrue();
            assertThat(result.floatValue()).isEqualTo(3.14f);
        }

        @Test
        @DisplayName("createDouble() creates DoubleNode")
        void createDoubleCreatesDoubleNode() {
            final JsonNode result = ops.createDouble(3.14159);

            assertThat(result.isDouble()).isTrue();
            assertThat(result.asDouble()).isEqualTo(3.14159);
        }

        @Test
        @DisplayName("createByte() creates ShortNode")
        void createByteCreatesShortNode() {
            final JsonNode result = ops.createByte((byte) 127);

            assertThat(result.isShort()).isTrue();
            assertThat(result.shortValue()).isEqualTo((short) 127);
        }

        @Test
        @DisplayName("createShort() creates ShortNode")
        void createShortCreatesShortNode() {
            final JsonNode result = ops.createShort((short) 32767);

            assertThat(result.isShort()).isTrue();
            assertThat(result.shortValue()).isEqualTo((short) 32767);
        }

        @Test
        @DisplayName("createBoolean() creates BooleanNode")
        void createBooleanCreatesBooleanNode() {
            assertThat(ops.createBoolean(true).asBoolean()).isTrue();
            assertThat(ops.createBoolean(false).asBoolean()).isFalse();
        }

        @Test
        @DisplayName("createNumeric() creates appropriate node type")
        void createNumericCreatesAppropriateNodeType() {
            assertThat(ops.createNumeric(42).isInt()).isTrue();
            assertThat(ops.createNumeric(42L).isLong()).isTrue();
            assertThat(ops.createNumeric(3.14f).isFloat()).isTrue();
            assertThat(ops.createNumeric(3.14).isDouble()).isTrue();
            assertThat(ops.createNumeric((short) 10).isShort()).isTrue();
            assertThat(ops.createNumeric((byte) 5).isShort()).isTrue();
        }
    }

    @Nested
    @DisplayName("Primitive Reading")
    class PrimitiveReading {

        @Test
        @DisplayName("getStringValue() returns string from TextNode")
        void getStringValueReturnsStringFromTextNode() {
            final DataResult<String> result = ops.getStringValue(TextNode.valueOf("hello"));

            assertThat(result.result()).contains("hello");
        }

        @Test
        @DisplayName("getStringValue() returns error for non-string")
        void getStringValueReturnsErrorForNonString() {
            assertThat(ops.getStringValue(IntNode.valueOf(42)).isError()).isTrue();
            assertThat(ops.getStringValue(factory.objectNode()).isError()).isTrue();
        }

        @Test
        @DisplayName("getNumberValue() returns number from numeric node")
        void getNumberValueReturnsNumberFromNumericNode() {
            final DataResult<Number> result = ops.getNumberValue(IntNode.valueOf(42));

            assertThat(result.result()).isPresent();
            assertThat(result.result().get().intValue()).isEqualTo(42);
        }

        @Test
        @DisplayName("getNumberValue() returns error for non-number")
        void getNumberValueReturnsErrorForNonNumber() {
            assertThat(ops.getNumberValue(TextNode.valueOf("test")).isError()).isTrue();
            assertThat(ops.getNumberValue(factory.objectNode()).isError()).isTrue();
        }

        @Test
        @DisplayName("getBooleanValue() returns boolean from BooleanNode")
        void getBooleanValueReturnsBooleanFromBooleanNode() {
            assertThat(ops.getBooleanValue(BooleanNode.TRUE).result()).contains(true);
            assertThat(ops.getBooleanValue(BooleanNode.FALSE).result()).contains(false);
        }

        @Test
        @DisplayName("getBooleanValue() returns error for non-boolean")
        void getBooleanValueReturnsErrorForNonBoolean() {
            assertThat(ops.getBooleanValue(TextNode.valueOf("test")).isError()).isTrue();
            assertThat(ops.getBooleanValue(IntNode.valueOf(42)).isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("List Operations")
    class ListOperations {

        @Test
        @DisplayName("createList() creates ArrayNode from stream")
        void createListCreatesArrayNodeFromStream() {
            final JsonNode result = ops.createList(Stream.of(
                    ops.createInt(1),
                    ops.createInt(2),
                    ops.createInt(3)
            ));

            assertThat(result.isArray()).isTrue();
            assertThat(result.size()).isEqualTo(3);
            assertThat(result.get(0).asInt()).isEqualTo(1);
            assertThat(result.get(1).asInt()).isEqualTo(2);
            assertThat(result.get(2).asInt()).isEqualTo(3);
        }

        @Test
        @DisplayName("getList() returns stream of elements")
        void getListReturnsStreamOfElements() {
            final ArrayNode array = factory.arrayNode();
            array.add(1);
            array.add(2);
            array.add(3);

            final DataResult<Stream<JsonNode>> result = ops.getList(array);

            assertThat(result.isSuccess()).isTrue();
            final List<JsonNode> list = result.result().orElseThrow().toList();
            assertThat(list).hasSize(3);
        }

        @Test
        @DisplayName("getList() returns error for non-array")
        void getListReturnsErrorForNonArray() {
            assertThat(ops.getList(factory.objectNode()).isError()).isTrue();
            assertThat(ops.getList(TextNode.valueOf("test")).isError()).isTrue();
        }

        @Test
        @DisplayName("mergeToList() appends to existing array")
        void mergeToListAppendsToExistingArray() {
            final ArrayNode array = factory.arrayNode();
            array.add(1);
            array.add(2);

            final DataResult<JsonNode> result = ops.mergeToList(array, ops.createInt(3));

            assertThat(result.isSuccess()).isTrue();
            final JsonNode merged = result.result().orElseThrow();
            assertThat(merged.size()).isEqualTo(3);
            assertThat(merged.get(2).asInt()).isEqualTo(3);
        }

        @Test
        @DisplayName("mergeToList() creates new array from null")
        void mergeToListCreatesNewArrayFromNull() {
            final DataResult<JsonNode> result = ops.mergeToList(NullNode.getInstance(), ops.createInt(1));

            assertThat(result.isSuccess()).isTrue();
            final JsonNode array = result.result().orElseThrow();
            assertThat(array.size()).isEqualTo(1);
            assertThat(array.get(0).asInt()).isEqualTo(1);
        }

        @Test
        @DisplayName("mergeToList() returns error for non-array input")
        void mergeToListReturnsErrorForNonArrayInput() {
            final DataResult<JsonNode> result = ops.mergeToList(factory.objectNode(), ops.createInt(1));

            assertThat(result.isError()).isTrue();
        }

        @Test
        @DisplayName("mergeToList() preserves original array immutability")
        void mergeToListPreservesOriginalArrayImmutability() {
            final ArrayNode original = factory.arrayNode();
            original.add(1);

            ops.mergeToList(original, ops.createInt(2));

            assertThat(original.size()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Map Operations")
    class MapOperations {

        @Test
        @DisplayName("createMap() creates ObjectNode from stream")
        void createMapCreatesObjectNodeFromStream() {
            final JsonNode result = ops.createMap(Stream.of(
                    Pair.of(ops.createString("name"), ops.createString("Alice")),
                    Pair.of(ops.createString("age"), ops.createInt(30))
            ));

            assertThat(result.isObject()).isTrue();
            assertThat(result.get("name").asText()).isEqualTo("Alice");
            assertThat(result.get("age").asInt()).isEqualTo(30);
        }

        @Test
        @DisplayName("getMapEntries() returns stream of entries")
        void getMapEntriesReturnsStreamOfEntries() {
            final ObjectNode object = factory.objectNode();
            object.put("name", "Bob");
            object.put("age", 25);

            final DataResult<Stream<Pair<JsonNode, JsonNode>>> result = ops.getMapEntries(object);

            assertThat(result.isSuccess()).isTrue();
            final List<Pair<JsonNode, JsonNode>> entries = result.result().orElseThrow().toList();
            assertThat(entries).hasSize(2);
        }

        @Test
        @DisplayName("getMapEntries() returns error for non-object")
        void getMapEntriesReturnsErrorForNonObject() {
            assertThat(ops.getMapEntries(factory.arrayNode()).isError()).isTrue();
        }

        @Test
        @DisplayName("mergeToMap() adds key-value to existing object")
        void mergeToMapAddsKeyValueToExistingObject() {
            final ObjectNode object = factory.objectNode();
            object.put("name", "Alice");

            final DataResult<JsonNode> result = ops.mergeToMap(
                    object,
                    ops.createString("age"),
                    ops.createInt(30)
            );

            assertThat(result.isSuccess()).isTrue();
            final JsonNode merged = result.result().orElseThrow();
            assertThat(merged.get("name").asText()).isEqualTo("Alice");
            assertThat(merged.get("age").asInt()).isEqualTo(30);
        }

        @Test
        @DisplayName("mergeToMap() creates new object from null")
        void mergeToMapCreatesNewObjectFromNull() {
            final DataResult<JsonNode> result = ops.mergeToMap(
                    NullNode.getInstance(),
                    ops.createString("key"),
                    ops.createString("value")
            );

            assertThat(result.isSuccess()).isTrue();
            final JsonNode object = result.result().orElseThrow();
            assertThat(object.get("key").asText()).isEqualTo("value");
        }

        @Test
        @DisplayName("mergeToMap() returns error for non-string key")
        void mergeToMapReturnsErrorForNonStringKey() {
            final DataResult<JsonNode> result = ops.mergeToMap(
                    factory.objectNode(),
                    ops.createInt(42),
                    ops.createString("value")
            );

            assertThat(result.isError()).isTrue();
        }

        @Test
        @DisplayName("mergeToMap() merges two objects")
        void mergeToMapMergesTwoObjects() {
            final ObjectNode first = factory.objectNode();
            first.put("a", 1);

            final ObjectNode second = factory.objectNode();
            second.put("b", 2);

            final DataResult<JsonNode> result = ops.mergeToMap(first, second);

            assertThat(result.isSuccess()).isTrue();
            final JsonNode merged = result.result().orElseThrow();
            assertThat(merged.get("a").asInt()).isEqualTo(1);
            assertThat(merged.get("b").asInt()).isEqualTo(2);
        }

        @Test
        @DisplayName("mergeToMap() preserves original object immutability")
        void mergeToMapPreservesOriginalObjectImmutability() {
            final ObjectNode original = factory.objectNode();
            original.put("key", "original");

            ops.mergeToMap(original, ops.createString("key2"), ops.createString("value2"));

            assertThat(original.size()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Field Operations")
    class FieldOperations {

        @Test
        @DisplayName("get() returns field value")
        void getReturnsFieldValue() {
            final ObjectNode object = factory.objectNode();
            object.put("name", "Alice");

            final JsonNode result = ops.get(object, "name");

            assertThat(result).isNotNull();
            assertThat(result.asText()).isEqualTo("Alice");
        }

        @Test
        @DisplayName("get() returns null for missing field")
        void getReturnsNullForMissingField() {
            final ObjectNode object = factory.objectNode();

            assertThat(ops.get(object, "missing")).isNull();
        }

        @Test
        @DisplayName("get() returns null for non-object")
        void getReturnsNullForNonObject() {
            assertThat(ops.get(factory.arrayNode(), "key")).isNull();
        }

        @Test
        @DisplayName("set() adds field to object")
        void setAddsFieldToObject() {
            final ObjectNode object = factory.objectNode();
            object.put("existing", "value");

            final JsonNode result = ops.set(object, "new", ops.createString("newValue"));

            assertThat(result.isObject()).isTrue();
            assertThat(result.get("new").asText()).isEqualTo("newValue");
            assertThat(result.get("existing").asText()).isEqualTo("value");
        }

        @Test
        @DisplayName("set() creates object for non-object input")
        void setCreatesObjectForNonObjectInput() {
            final JsonNode result = ops.set(factory.arrayNode(), "key", ops.createString("value"));

            assertThat(result.isObject()).isTrue();
            assertThat(result.get("key").asText()).isEqualTo("value");
        }

        @Test
        @DisplayName("set() preserves original object immutability")
        void setPreservesOriginalObjectImmutability() {
            final ObjectNode original = factory.objectNode();
            original.put("key", "original");

            ops.set(original, "key", ops.createString("modified"));

            assertThat(original.get("key").asText()).isEqualTo("original");
        }

        @Test
        @DisplayName("remove() removes field from object")
        void removeRemovesFieldFromObject() {
            final ObjectNode object = factory.objectNode();
            object.put("keep", "value1");
            object.put("remove", "value2");

            final JsonNode result = ops.remove(object, "remove");

            assertThat(result.isObject()).isTrue();
            assertThat(result.has("keep")).isTrue();
            assertThat(result.has("remove")).isFalse();
        }

        @Test
        @DisplayName("remove() returns input unchanged for non-object")
        void removeReturnsInputUnchangedForNonObject() {
            final ArrayNode array = factory.arrayNode();

            final JsonNode result = ops.remove(array, "key");

            assertThat(result).isSameAs(array);
        }

        @Test
        @DisplayName("remove() preserves original object immutability")
        void removePreservesOriginalObjectImmutability() {
            final ObjectNode original = factory.objectNode();
            original.put("key", "value");

            ops.remove(original, "key");

            assertThat(original.has("key")).isTrue();
        }

        @Test
        @DisplayName("has() returns true for existing field")
        void hasReturnsTrueForExistingField() {
            final ObjectNode object = factory.objectNode();
            object.put("name", "Alice");

            assertThat(ops.has(object, "name")).isTrue();
        }

        @Test
        @DisplayName("has() returns false for missing field")
        void hasReturnsFalseForMissingField() {
            final ObjectNode object = factory.objectNode();

            assertThat(ops.has(object, "missing")).isFalse();
        }

        @Test
        @DisplayName("has() returns false for non-object")
        void hasReturnsFalseForNonObject() {
            assertThat(ops.has(factory.arrayNode(), "key")).isFalse();
        }
    }

    @Nested
    @DisplayName("Conversion")
    class Conversion {

        @Test
        @DisplayName("convertTo() converts primitives from same ops")
        void convertToConvertsPrimitivesFromSameOps() {
            final JsonNode original = ops.createString("hello");

            final JsonNode result = ops.convertTo(ops, original);

            assertThat(result.asText()).isEqualTo("hello");
        }

        @Test
        @DisplayName("convertTo() converts numbers")
        void convertToConvertsNumbers() {
            final JsonNode original = ops.createInt(42);

            final JsonNode result = ops.convertTo(ops, original);

            assertThat(result.asInt()).isEqualTo(42);
        }

        @Test
        @DisplayName("convertTo() converts booleans")
        void convertToConvertsBooleans() {
            final JsonNode original = ops.createBoolean(true);

            final JsonNode result = ops.convertTo(ops, original);

            assertThat(result.asBoolean()).isTrue();
        }

        @Test
        @DisplayName("convertTo() converts lists")
        void convertToConvertsLists() {
            final JsonNode original = ops.createList(Stream.of(
                    ops.createInt(1),
                    ops.createInt(2)
            ));

            final JsonNode result = ops.convertTo(ops, original);

            assertThat(result.isArray()).isTrue();
            assertThat(result.size()).isEqualTo(2);
        }

        @Test
        @DisplayName("convertTo() converts maps")
        void convertToConvertsMaps() {
            final JsonNode original = ops.createMap(Stream.of(
                    Pair.of(ops.createString("key"), ops.createString("value"))
            ));

            final JsonNode result = ops.convertTo(ops, original);

            assertThat(result.isObject()).isTrue();
            assertThat(result.get("key").asText()).isEqualTo("value");
        }

        @Test
        @DisplayName("convertTo() returns empty for unrecognized type")
        void convertToReturnsEmptyForUnrecognizedType() {
            final JsonNode result = ops.convertTo(ops, NullNode.getInstance());

            assertThat(result).isEqualTo(NullNode.getInstance());
        }
    }

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCases {

        @Test
        @DisplayName("handles empty string")
        void handlesEmptyString() {
            final JsonNode created = ops.createString("");
            final DataResult<String> read = ops.getStringValue(created);

            assertThat(read.result()).contains("");
        }

        @Test
        @DisplayName("handles zero values")
        void handlesZeroValues() {
            assertThat(ops.createInt(0).asInt()).isZero();
            assertThat(ops.createLong(0L).asLong()).isZero();
            assertThat(ops.createFloat(0f).floatValue()).isZero();
            assertThat(ops.createDouble(0.0).asDouble()).isZero();
        }

        @Test
        @DisplayName("handles negative values")
        void handlesNegativeValues() {
            assertThat(ops.createInt(-42).asInt()).isEqualTo(-42);
            assertThat(ops.createLong(-100L).asLong()).isEqualTo(-100L);
            assertThat(ops.createDouble(-3.14).asDouble()).isEqualTo(-3.14);
        }

        @Test
        @DisplayName("handles special floating point values")
        void handlesSpecialFloatingPointValues() {
            assertThat(ops.createDouble(Double.MAX_VALUE).asDouble()).isEqualTo(Double.MAX_VALUE);
            assertThat(ops.createDouble(Double.MIN_VALUE).asDouble()).isEqualTo(Double.MIN_VALUE);
        }

        @Test
        @DisplayName("handles empty list")
        void handlesEmptyList() {
            final JsonNode list = ops.createList(Stream.empty());

            assertThat(list.isArray()).isTrue();
            assertThat(list.size()).isZero();
        }

        @Test
        @DisplayName("handles empty map")
        void handlesEmptyMap() {
            final JsonNode map = ops.createMap(Stream.empty());

            assertThat(map.isObject()).isTrue();
            assertThat(map.size()).isZero();
        }

        @Test
        @DisplayName("handles nested structures")
        void handlesNestedStructures() {
            final JsonNode nested = ops.createMap(Stream.of(
                    Pair.of(
                            ops.createString("items"),
                            ops.createList(Stream.of(
                                    ops.createMap(Stream.of(
                                            Pair.of(ops.createString("id"), ops.createInt(1))
                                    ))
                            ))
                    )
            ));

            assertThat(nested.isObject()).isTrue();
            assertThat(nested.get("items").isArray()).isTrue();
            assertThat(nested.get("items").get(0).isObject()).isTrue();
        }

        @Test
        @DisplayName("createMap() skips null keys")
        void createMapSkipsNullKeys() {
            final JsonNode map = ops.createMap(Stream.of(
                    Pair.of(null, ops.createString("value")),
                    Pair.of(ops.createString("key"), ops.createString("value"))
            ));

            assertThat(map.size()).isEqualTo(1);
            assertThat(map.has("key")).isTrue();
        }

        @Test
        @DisplayName("createMap() leaves null values out")
        void createMapLeavesNullValuesOut() {
            final JsonNode map = ops.createMap(Stream.of(
                    Pair.of(ops.createString("key"), null),
                    Pair.of(ops.createString("other"), ops.empty())
            ));

            assertThat(map).isEqualTo(ops.emptyMap());
        }
    }

    @Nested
    @DisplayName("Null Values")
    class NullValues {

        private final JsonNode data = ops.set(ops.emptyMap(), "nickname", ops.createString("Al"));

        @Test
        @DisplayName("a field with null is left out by every method")
        void fieldWithNullIsLeftOut() {
            final JsonNode withNull = JacksonJsonOps.INSTANCE.mapper().createObjectNode().putNull("nickname");

            assertThat(ops.convertTo(GsonOps.INSTANCE, JsonParser.parseString("{\"nickname\":null}")))
                    .isEqualTo(ops.emptyMap());
            assertThat(ops.convertTo(ops, withNull)).isEqualTo(ops.emptyMap());
            assertThat(ops.set(this.data, "nickname", ops.empty())).isEqualTo(ops.emptyMap());
            assertThat(ops.set(ops.createInt(1), "nickname", ops.empty())).isEqualTo(ops.emptyMap());
            assertThat(ops.mergeToMap(this.data, ops.createString("nickname"), ops.empty()).result())
                    .contains(ops.emptyMap());
            assertThat(ops.mergeToMap(this.data, withNull).result()).contains(ops.emptyMap());
            assertThat(this.data.get("nickname").asText()).isEqualTo("Al");
        }

        @Test
        @DisplayName("null inside an inserted object is left out as well")
        void nestedNullIsLeftOut() {
            final JsonNode withNull = JacksonJsonOps.INSTANCE.mapper().createObjectNode().putNull("a").put("b", 1);

            assertThat(ops.set(ops.emptyMap(), "x", withNull)).hasToString("{\"x\":{\"b\":1}}");
            assertThat(ops.mergeToList(ops.emptyList(), withNull).result().orElseThrow()).hasToString("[{\"b\":1}]");
        }

        @Test
        @DisplayName("null in a list is an error")
        void nullInAListIsAnError() {
            assertThatThrownBy(() -> ops.convertTo(GsonOps.INSTANCE, JsonParser.parseString("{\"a\":[1,null]}")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("null");
            assertThatThrownBy(() -> ops.createList(Stream.of(ops.createInt(1), ops.empty())))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(ops.mergeToList(ops.emptyList(), ops.empty()).isError()).isTrue();

            final JsonNode list = JacksonJsonOps.INSTANCE.mapper().createArrayNode().addNull();
            assertThat(ops.mergeToList(ops.emptyList(), list).isError()).isTrue();
            assertThat(ops.mergeToMap(ops.emptyMap(), ops.createString("a"), list).isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("Written Text")
    class WrittenText {

        private final TomlMapper mapper = JacksonTomlOps.INSTANCE.mapper();

        @ParameterizedTest
        @ValueSource(strings = {"# nothing set\n", "a = inf", "a = -inf", "a = nan", "[a]", "a = [inf, 'x', {b = nan}]",
                "ratio = 2.0\nn = 2", "version = 1.10", "a = 1e3", "a = 1.0e1", "a = [5e0, -10.0e-1]", "big = 123456789012345678901234567890",
                "[[recent]]\nname = 'x'\n[window]\nwidth = 800"})
        @DisplayName("can be read again and gives the same data")
        void canBeReadAgain(@NotNull final String toml) throws Exception {
            final JsonNode data = this.mapper.readTree(toml);

            assertThat(this.mapper.readTree(this.mapper.writeValueAsString(data))).isEqualTo(data);
            assertThat(this.mapper.readTree(this.mapper.writeValueAsBytes(data))).isEqualTo(data);
            assertThat(this.mapper.readTree(this.mapper.writer().writeValueAsString(data))).isEqualTo(data);
            assertThat(this.mapper.readTree(this.mapper.writerWithDefaultPrettyPrinter().writeValueAsString(data)))
                    .isEqualTo(data);
        }

        @Test
        @DisplayName("is written the same way for Java objects, and trees can still be made of any value")
        void appliesToJavaObjects() throws Exception {
            assertThat(this.mapper.writeValueAsString(Map.of())).isEmpty();
            assertThat(this.mapper.writeValueAsString(Map.of("a", Map.of("b", Double.POSITIVE_INFINITY))))
                    .isEqualToNormalizingNewlines("a.b = inf\n");
            assertThat(this.mapper.writeValueAsString(Map.of("a", new double[]{1.5, Double.NaN})))
                    .isEqualToNormalizingNewlines("a = [1.5, nan]\n");
            assertThat(this.mapper.<JsonNode>valueToTree(List.of(Double.NaN)).get(0).isDouble()).isTrue();
        }

        @Test
        @DisplayName("keeps decimals, writes no fields as nothing and uses the TOML names of inf and nan")
        void usesTomlSpelling() throws Exception {
            assertThat(this.mapper.writeValueAsString(this.mapper.readTree("ratio = 2.0\nn = 2")))
                    .isEqualToNormalizingNewlines("ratio = 2.0\nn = 2\n");
            assertThat(this.mapper.writeValueAsString(ops.remove(this.mapper.readTree("a = 1"), "a"))).isEmpty();
            assertThat(this.mapper.writeValueAsString(ops.set(ops.emptyMap(), "a", ops.createDouble(Double.NaN))))
                    .isEqualToNormalizingNewlines("a = nan\n");
            assertThat(this.mapper.writeValueAsString(
                    ops.set(ops.emptyMap(), "a", ops.createFloat(Float.NEGATIVE_INFINITY))))
                    .isEqualToNormalizingNewlines("a = -inf\n");
        }

        @Test
        @DisplayName("is an error for data that TOML cannot hold")
        void isAnErrorForDataThatTomlCannotHold() {
            final JsonNode withNull = JacksonJsonOps.INSTANCE.mapper().createObjectNode().putNull("a");

            for (final JsonNode data : List.of(withNull, ops.emptyList(), ops.createList(Stream.of(ops.createInt(1))),
                    ops.createInt(1), ops.createString("x"), ops.createBoolean(true), ops.createDouble(1.5),
                    ops.createNumeric(BigInteger.TEN), ops.createNumeric(BigDecimal.TEN), ops.empty())) {
                assertThatThrownBy(() -> this.mapper.writeValueAsString(data)).as("%s", data)
                        .isInstanceOf(JsonProcessingException.class);
            }
        }
    }

    @Nested
    @DisplayName("Long Integers")
    class LongIntegers {

        private final TomlMapper mapper = JacksonTomlOps.INSTANCE.mapper();

        @ParameterizedTest
        @ValueSource(strings = {"999999999999999999", "-999999999999999999", "1000000000000000000", "1234567890123456789",
                "-1234567890123456789", "9223372036854775807", "-9223372036854775807", "-9223372036854775808",
                "9223372036854775808", "-9223372036854775809", "9999999999999999999", "-12345678901234567890",
                "-123456789012345678901", "123456789012345678901"})
        @DisplayName("are read with all digits and the sign, and written the same way")
        void keepTheirValue(@NotNull final String number) throws Exception {
            final BigInteger value = new BigInteger(number);
            final Number expected = value.bitLength() < Long.SIZE ? (Number) value.longValueExact() : value;

            for (final String text : List.of(number, number.replaceAll("(?<=\\d)(?=\\d)", "_"))) {
                final JsonNode data = this.mapper.readTree("id = " + text);

                assertThat(data.get("id").isIntegralNumber()).as(text).isTrue();
                assertThat(data.get("id").numberValue()).as(text).isEqualTo(expected);
                assertThat(this.mapper.writeValueAsString(data)).isEqualToNormalizingNewlines("id = " + number + "\n");
            }
        }

        @Test
        @DisplayName("are read from every source and into Java objects")
        void areReadFromEverySource(@TempDir @NotNull final Path directory) throws Exception {
            final String toml = "name = 'ä€😀'\nid = -1234567890123456789\nother = 1234567890123456789";
            final byte[] bytes = toml.getBytes(StandardCharsets.UTF_8);
            final Path file = Files.write(directory.resolve("data.toml"), bytes);
            final JsonNode expected = this.mapper.createObjectNode().put("name", "ä€😀")
                    .put("id", -1234567890123456789L).put("other", 1234567890123456789L);

            assertThat(this.mapper.readTree(toml)).isEqualTo(expected);
            assertThat(this.mapper.readTree(bytes)).isEqualTo(expected);
            assertThat(this.mapper.readTree(new ByteArrayInputStream(bytes))).isEqualTo(expected);
            assertThat(this.mapper.readTree(new StringReader(toml))).isEqualTo(expected);
            assertThat(this.mapper.readTree(file.toFile())).isEqualTo(expected);
            assertThat(this.mapper.reader().readTree(toml)).isEqualTo(expected);
            assertThat(this.mapper.readValue(toml, Ids.class))
                    .isEqualTo(new Ids("ä€😀", -1234567890123456789L, 1234567890123456789L));
        }

        @Test
        @DisplayName("leave the source closed, as for every other file")
        void sourceIsClosed() throws Exception {
            final AtomicInteger closed = new AtomicInteger();
            final InputStream stream = new ByteArrayInputStream("a = 1".getBytes(StandardCharsets.UTF_8)) {
                @Override
                public void close() {
                    closed.incrementAndGet();
                }
            };
            final Reader reader = new StringReader("a = 1") {
                @Override
                public void close() {
                    closed.incrementAndGet();
                }
            };

            this.mapper.readTree(stream);
            assertThat(closed).hasPositiveValue();
            closed.set(0);
            this.mapper.readTree(reader);
            assertThat(closed).hasPositiveValue();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "1234567890123456789 = 1",
                "-1234567890123456789 = 1",
                "a.1234567890123456789.b = 1",
                "a = 1\n1234567890123456789 = 2",
                "[1234567890123456789]\nx = 1\n[-1234567890123456789.a]\nx = 1",
                "[[1234567890123456789]]\nx = 1",
                "a = {1234567890123456789 = 1, -1234567890123456789 = [2, 3], b.1234567890123456789 = 'x'}",
                "a = [{-1234567890123456789 = 1}, {1234567890123456789 = 1}]",
                "a = [\n1,\n{b = 1},\n]\n1234567890123456789 = 1",
                "a = '-1234567890123456789'",
                "a = \"= -1234567890123456789\"",
                "a = \"\\\" = -1234567890123456789\"",
                "a = '\\'\n1234567890123456789 = 1",
                "a = '''\nb = -1234567890123456789\n'''",
                "a = '''b' = -1234567890123456789'''''",
                "a = \"\"\"\nb = -1234567890123456789 \\\"\"\" = -1234567890123456789\n\"\"\"",
                "a = \"\"\"x\"\"\"\"\"\n1234567890123456789 = 1",
                "a = ''\n1234567890123456789 = \"\"",
                "'= [' = 1\n1234567890123456789 = 1",
                "# a = -1234567890123456789\na = 1 # = -1234567890123456789",
                "a = [ # [ '\n1 ] # = [\n1234567890123456789 = 1",
                "a = 0x1234567890123456789\nb = 0xDEADBEEFDEADBEEF",
                "a = 0o1234567012345670123\nb = 0b1010101010101010101010101",
                "a = 1234567890123456789.5\nb = -1234567890123456789e5\nc = -1.1234567890123456789",
                "a = 1e-1234567890123456789012",
                "a = 1979-05-27T07:32:00.1234567890123456789Z\nb = 1979-05-27 07:32:00.123456",
                "a = 00000000001234567890",
                "a = -01234567890123456789",
                "a = 1__234567890123456789",
                "a = -1234567890123456789_",
                "a = - 1234567890123456789",
                "a = 1234567890123456789x",
                "a = \"\"\"= -1234567890123456789",
                "a = '= -1234567890123456789",
                "a = -1234567890123456789.0000000000000000000000000000000000000000",
                "a = -1234567890123456789.00000000000000000000000000000000000000000",
                "a = -1234567890123456789.000000000000000000000000000000000000000",
                "a = -1234567890123456789.0000000000000000000000000000000000000000e0",
                "a = -12345678901234567890000000000000000000000000000000000000000e-40",
                "a = -1_234_567_890_123_456_789.0000_0000_0000_0000_0000_0000_0000_0000_0000_0000",
                "a = [-9223372036854775808.0000000000000000000000000000000000000000, 1.5]",
                "a = {b = -123456789012345678901234567890.00000000000000000000000000000000000000000000}",
                "a = -01234567890123456789.0000000000000000000000000000000000000000",
                "a = -1234567890123456789.0000000000000000000000000000000000000000_",
                "a = -1234567890123456789.0000000000000000000000000000000000000000e",
                "'-1234567890123456789.0000000000000000000000000000000000000000' = 1",
                "a = '-1234567890123456789.0000000000000000000000000000000000000000'"})
        @DisplayName("are only changed where the value is an integer")
        void otherTextIsUntouched(@NotNull final String toml) {
            assertThat(outcome(this.mapper, toml)).isEqualTo(outcome(TomlMapper.builder()
                    .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES).build(), toml));
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "[ -1234567890123456789 , +1234567890123456789,-1234567890123456789]",
                "[[-1234567890123456789, 1234567890123456789], [-1234567890123456789]]",
                "[\n# a comment ] '\n'''\n]''', {a.b = {c = -1234567890123456789}, d = -1234567890123456789},"
                        + " -1234567890123456789 # end\n]",
                "{a = 'x', b = [1, 2], c = -1234567890123456789}",
                "-1234567890123456789# comment",
                "\t-1234567890123456789\r\nb = -1234567890123456789\r\n[c]\r\nd = [1]\r\ne=-1234567890123456789"})
        @DisplayName("are read at every place of a value")
        void areReadAtEveryPlace(@NotNull final String value) throws Exception {
            final JsonNode expected = this.mapper.readTree("a = " + value.replace("1234567890123456789", "42"));

            assertThat(this.mapper.readTree("a = " + value).toString().replace("1234567890123456789", "42"))
                    .isEqualTo(expected.toString());
        }

        /**
         * Returns the data, or only that reading failed: the text of an error can show another column.
         */
        @NotNull
        private static String outcome(@NotNull final TomlMapper mapper, @NotNull final String toml) {
            try {
                return mapper.readTree(toml).toString();
            } catch (final JsonProcessingException e) {
                return "error";
            }
        }

        record Ids(@JsonProperty("name") String name, @JsonProperty("id") long id, @JsonProperty("other") Long other) {
        }
    }

    @Nested
    @DisplayName("Decimals in the spelling of a long integer")
    class DecimalsLikeLongIntegers {

        /** A decimal with 19 digits before the point and 40 zeros after it. */
        private static final String FORTY = "-1234567890123456789.0000000000000000000000000000000000000000";

        private final TomlMapper mapper = JacksonTomlOps.INSTANCE.mapper();

        @ParameterizedTest
        @ValueSource(strings = {FORTY, FORTY + "0", FORTY + "00000000000000000000000000000000000000000",
                "-9223372036854775808.0000000000000000000000000000000000000000",
                "-9223372036854775809.0000000000000000000000000000000000000000",
                "-123456789012345678901234567890.0000000000000000000000000000000000000000",
                "-1000000000000000000.0000000000000000000000000000000000000000",
                "-1234567890123456789.0000000000000000000000000000000000000001"})
        @DisplayName("are read as the decimal that is written, with every zero, and written the same way")
        void stayDecimals(@NotNull final String decimal) throws Exception {
            final JsonNode data = this.mapper.readTree("a = " + decimal);

            assertThat(data.get("a").isBigDecimal()).as(decimal).isTrue();
            assertThat(data.get("a").decimalValue()).isEqualTo(new BigDecimal(decimal));
            assertThat(data.get("a").decimalValue().scale()).isEqualTo(decimal.length() - decimal.indexOf('.') - 1);
            assertThat(this.mapper.writeValueAsString(data)).isEqualToNormalizingNewlines("a = " + decimal + "\n");
        }

        @Test
        @DisplayName("are read as decimals in exponent form and with underscores, keeping their scale")
        void otherSpellings() throws Exception {
            final JsonNode data = this.mapper.readTree("""
                    a = -12345678901234567890000000000000000000000000000000000000000e-40
                    b = -1_234_567_890_123_456_789.0000_0000_0000_0000_0000_0000_0000_0000_0000_0000
                    c = -1234567890123456789.0000000000000000000000000000000000000000E+0
                    d = -123456789012345678900000000000000000000000000000000000000000E-41
                    """);

            assertThat(data.get("a").decimalValue()).isEqualTo(new BigDecimal(FORTY));
            assertThat(data.get("b").decimalValue()).isEqualTo(new BigDecimal(FORTY));
            assertThat(data.get("c").decimalValue()).isEqualTo(new BigDecimal(FORTY));
            assertThat(data.get("d").decimalValue()).isEqualTo(new BigDecimal(FORTY + "0"));
        }

        @Test
        @DisplayName("stay decimals beside the integers they look like, in tables, inline tables and arrays")
        void besideIntegers() throws Exception {
            final JsonNode data = this.mapper.readTree("a = -1234567890123456789\nb = " + FORTY + "\n"
                    + "c = [" + FORTY + ", -1234567890123456789, {d = " + FORTY + "}]\n[e]\nf = " + FORTY + "\n");

            assertThat(data.toString()).isEqualTo("{\"a\":-1234567890123456789,\"b\":" + FORTY + ",\"c\":["
                    + FORTY + ",-1234567890123456789,{\"d\":" + FORTY + "}],\"e\":{\"f\":" + FORTY + "}}");
            assertThat(this.mapper.readTree(this.mapper.writeValueAsString(data))).isEqualTo(data);
        }

        @Test
        @DisplayName("are kept as they are when a tree is built in Java with the mapper")
        void javaTreesAreUntouched() {
            final BigDecimal decimal = new BigDecimal(FORTY);
            final BigDecimal longer = new BigDecimal(FORTY + "0");

            assertThat(this.mapper.createObjectNode().put("a", decimal).get("a").decimalValue()).isEqualTo(decimal);
            assertThat(this.mapper.<JsonNode>valueToTree(Map.of("a", longer)).get("a").decimalValue())
                    .isEqualTo(longer);
            assertThat(this.mapper.getNodeFactory().numberNode(decimal).decimalValue()).isEqualTo(decimal);
            assertThat(this.mapper.convertValue(Map.of("a", decimal), JsonNode.class).get("a").decimalValue())
                    .isEqualTo(decimal);
        }

        @Test
        @DisplayName("are read the same way by a copy of the mapper, which also reads long integers")
        void copyReadsTheSame() throws Exception {
            final String toml = "a = -12345678901234567890\nb = -1234567890123456789\nc = " + FORTY + "\n";

            final JsonNode data = this.mapper.copy().readTree(toml);

            assertThat(data).isEqualTo(this.mapper.readTree(toml));
            assertThat(data.toString())
                    .isEqualTo("{\"a\":-12345678901234567890,\"b\":-1234567890123456789,\"c\":" + FORTY + "}");
        }

        @Test
        @DisplayName("are read in fields of a tree type and through a reader that selects a part")
        void treeFieldsAndPointers() throws Exception {
            final String toml = "[n]\na = -12345678901234567890\nb = " + FORTY + "\nl = [-1234567890123456789, "
                    + FORTY + "]\n";

            final Holder holder = this.mapper.readValue(toml, Holder.class);

            assertThat(holder.n().toString())
                    .isEqualTo("{\"a\":-12345678901234567890,\"b\":" + FORTY + ",\"l\":[-1234567890123456789,"
                            + FORTY + "]}");
            assertThat(this.mapper.reader().at("/n").readTree(toml)).isEqualTo(holder.n());
            assertThat(this.mapper.readValue(toml, ObjectNode.class).get("n")).isEqualTo(holder.n());
        }

        @Test
        @DisplayName("keep their value in a map and in typed fields")
        void keepTheirValueInJavaObjects() throws Exception {
            final Map<?, ?> map = this.mapper.readValue("a = " + FORTY + "\nb = -12345678901234567890", Map.class);

            assertThat((BigDecimal) map.get("a")).isEqualByComparingTo(FORTY);
            assertThat(new BigDecimal(String.valueOf(map.get("b")))).isEqualByComparingTo("-12345678901234567890");
        }

        @Test
        @DisplayName("are read up to the length of number that Jackson reads, although they are longer inside")
        void longestNumbers() throws Exception {
            final String integer = "-" + "9".repeat(1000);
            final String decimal = "-" + "9".repeat(958) + "." + "0".repeat(40);

            final JsonNode data = this.mapper.readTree("a = " + integer + "\nb = " + decimal);

            assertThat(data.get("a").bigIntegerValue()).isEqualTo(new BigInteger(integer));
            assertThat(data.get("b").decimalValue()).isEqualTo(new BigDecimal(decimal));
            assertThatThrownBy(() -> this.mapper.readTree("a = -" + "9".repeat(1100)))
                    .isInstanceOf(JsonProcessingException.class);
        }

        record Holder(@JsonProperty("n") ObjectNode n) {
        }
    }
}
