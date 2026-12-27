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

package de.splatgames.aether.datafixers.examples.docs.types;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Data as plain Java objects: {@code Map}, {@code List}, {@code String}, numbers, booleans. */
// @start region="howto-ops-values"
public final class JavaOps implements DynamicOps<Object> {

    public static final JavaOps INSTANCE = new JavaOps();

    private static final Object EMPTY = new Object() {
        @Override public String toString() { return "null"; }
    };

    private JavaOps() {
    }

    @Override public Object empty() { return EMPTY; }
    @Override public Object createString(String value) { return value; }
    @Override public Object createInt(int value) { return value; }
    @Override public Object createLong(long value) { return value; }
    @Override public Object createFloat(float value) { return value; }
    @Override public Object createDouble(double value) { return value; }
    @Override public Object createByte(byte value) { return value; }
    @Override public Object createShort(short value) { return value; }
    @Override public Object createBoolean(boolean value) { return value; }
    @Override public Object createNumeric(Number value) { return value; }
    // @end

    // @start region="howto-ops-null"
    /** Prepares the tree of a parser: Java null becomes empty(). */
    public static Object wrap(Object tree) {
        return replace(tree, null, EMPTY);
    }

    /** Prepares a result for the writer: empty() becomes Java null. */
    public static Object unwrap(Object tree) {
        return replace(tree, EMPTY, null);
    }

    private static Object replace(Object node, Object from, Object to) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) ->
                    copy.put(String.valueOf(key), replace(value, from, to)));
            return copy;
        }
        if (node instanceof List<?> list) {
            return list.stream().map(entry -> replace(entry, from, to)).toList();
        }
        return node == from ? to : node;
    }
    // @end

    // @start region="howto-ops-read"
    @Override public boolean isString(Object v) { return v instanceof String; }
    @Override public boolean isNumber(Object v) { return v instanceof Number; }
    @Override public boolean isBoolean(Object v) { return v instanceof Boolean; }
    @Override public boolean isList(Object v) { return v instanceof List; }
    @Override public boolean isMap(Object v) { return v instanceof Map; }

    @Override
    public DataResult<String> getStringValue(Object input) {
        return cast(String.class, input, "string");
    }

    @Override
    public DataResult<Number> getNumberValue(Object input) {
        return cast(Number.class, input, "number");
    }

    @Override
    public DataResult<Boolean> getBooleanValue(Object input) {
        return cast(Boolean.class, input, "boolean");
    }

    private static <A> DataResult<A> cast(
            Class<A> type, Object input, String expected) {
        return type.isInstance(input)
                ? DataResult.success(type.cast(input))
                : DataResult.error("Not a " + expected + ": " + kind(input));
    }
    // @end

    // @start region="howto-ops-kind"
    private static String kind(Object input) {
        return input == EMPTY ? "null"
                : input instanceof Map ? "map"
                : input instanceof List ? "list"
                : input instanceof String ? "string"
                : input instanceof Number ? "number"
                : input instanceof Boolean ? "boolean"
                : input.getClass().getSimpleName();
    }
    // @end

    // @start region="howto-ops-lists"
    @Override
    public Object emptyList() {
        return List.of();
    }

    @Override
    public Object createList(Stream<Object> values) {
        return values.toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public DataResult<Stream<Object>> getList(Object input) {
        return cast(List.class, input, "list")
                .map(list -> ((List<Object>) list).stream());
    }

    @Override
    public DataResult<Object> mergeToList(Object list, Object value) {
        return getList(list == EMPTY ? emptyList() : list)
                .map(values -> Stream.concat(values, Stream.of(value)).toList());
    }
    // @end

    // @start region="howto-ops-fields"
    @Override public Object get(Object value, String key) {
        return fields(value).get(key);
    }

    @Override public boolean has(Object value, String key) {
        return fields(value).containsKey(key);
    }

    @Override
    public Object set(Object value, String key, Object newValue) {
        Map<String, Object> copy = new LinkedHashMap<>(fields(value));
        copy.put(key, newValue);
        return copy;
    }

    @Override
    public Object remove(Object value, String key) {
        if (!isMap(value)) {
            return value; // no fields: keep it
        }
        Map<String, Object> copy = new LinkedHashMap<>(fields(value));
        copy.remove(key);
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }
    // @end

    // @start region="howto-ops-maps"
    @Override public Object emptyMap() { return Map.of(); }

    @Override
    public Object createMap(Stream<Pair<Object, Object>> entries) {
        Map<String, Object> map = new LinkedHashMap<>();
        entries.forEach(e -> map.put(String.valueOf(e.first()), e.second()));
        return map;
    }

    @Override
    public DataResult<Stream<Pair<Object, Object>>> getMapEntries(Object input) {
        return cast(Map.class, input, "map")
                .map(map -> fields(map).entrySet().stream()
                        .map(entry -> Pair.of(entry.getKey(), entry.getValue())));
    }

    @Override
    public DataResult<Object> mergeToMap(Object map, Object key, Object value) {
        return getStringValue(key)
                .flatMap(name -> mergeToMap(map, Map.of(name, value)));
    }

    @Override
    public DataResult<Object> mergeToMap(Object map, Object other) {
        return getMapEntries(map == EMPTY ? emptyMap() : map)
                .flatMap(first -> getMapEntries(other == EMPTY ? emptyMap() : other)
                        .map(second -> createMap(Stream.concat(first, second))));
    }
    // @end

    // @start region="howto-ops-convert"
    @Override
    public <U> Object convertTo(DynamicOps<U> ops, U input) {
        if (ops.isMap(input)) {
            return createMap(ops.getMapEntries(input).orElse(Stream.empty())
                    .map(entry -> Pair.of(
                            convertTo(ops, entry.first()),
                            convertTo(ops, entry.second()))));
        }
        if (ops.isList(input)) {
            return createList(ops.getList(input).orElse(Stream.empty())
                    .map(value -> convertTo(ops, value)));
        }
        if (ops.isString(input)) {
            return ops.getStringValue(input).orElse(null);
        }
        if (ops.isNumber(input)) {
            return ops.getNumberValue(input).orElse(null);
        }
        if (ops.isBoolean(input)) {
            return ops.getBooleanValue(input).orElse(null);
        }
        if (ops.empty().equals(input)) {
            return EMPTY;
        }
        throw new IllegalArgumentException("Unsupported: " + input.getClass());
    }
}
// @end
