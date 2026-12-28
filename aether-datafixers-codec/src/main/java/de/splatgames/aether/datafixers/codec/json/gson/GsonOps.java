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

package de.splatgames.aether.datafixers.codec.json.gson;

import com.google.common.base.Preconditions;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.internal.TreeCopy;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * A {@link DynamicOps} implementation for Google Gson's {@link JsonElement} type hierarchy.
 *
 * <p>This class provides format-agnostic data manipulation capabilities for Gson's JSON
 * representation, enabling the Aether Datafixers system to read, write, and transform
 * JSON data without coupling application code to Gson-specific APIs. It serves as the
 * bridge between the abstract data fixer operations and Gson's concrete JSON model.</p>
 *
 * <h2>Design Pattern</h2>
 * <p>This class implements the Singleton pattern. Use {@link #INSTANCE} for all operations.
 * The singleton design is appropriate because:</p>
 * <ul>
 *   <li>The class maintains no mutable state</li>
 *   <li>All operations are purely functional transformations</li>
 *   <li>A single instance reduces memory overhead and GC pressure</li>
 * </ul>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Basic Encoding/Decoding</h3>
 * <pre>{@code
 * // Encode a value to JSON using a codec
 * DataResult<JsonElement> encoded = playerCodec.encodeStart(GsonOps.INSTANCE, player);
 *
 * // Decode JSON to a typed value. Use parse() when you only want the value;
 * // decode() additionally returns the unconsumed remainder of the input.
 * DataResult<Player> decoded = playerCodec.parse(GsonOps.INSTANCE, jsonElement);
 * }</pre>
 *
 * <h3>Creating Dynamic Wrappers</h3>
 * <pre>{@code
 * // Wrap existing JSON data for manipulation
 * Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, existingJson);
 *
 * // Access nested fields. getOrEmpty is safe if one is missing: get returns null then
 * Optional<String> name = dynamic.getOrEmpty("player").getOrEmpty("name").asString().result();
 *
 * // Transform data
 * Dynamic<JsonElement> updated = dynamic.set("version", dynamic.createInt(2));
 * }</pre>
 *
 * <h3>Format Conversion</h3>
 * <pre>{@code
 * // Convert from Jackson JsonNode to Gson JsonElement
 * JsonElement gsonJson = GsonOps.INSTANCE.convertTo(JacksonJsonOps.INSTANCE, jacksonNode);
 *
 * // Convert from YAML to Gson JSON
 * JsonElement fromYaml = GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, yamlData);
 * }</pre>
 *
 * <h2>Type Mapping</h2>
 * <p>The following table shows how Java/abstract types map to Gson JSON types:</p>
 * <table class="striped">
 *   <caption>Type Mapping between Java and Gson</caption>
 *   <tr><th>Java Type</th><th>Gson Type</th><th>Notes</th></tr>
 *   <tr><td>{@code boolean}</td><td>{@link JsonPrimitive}</td><td>Created via {@code new JsonPrimitive(boolean)}</td></tr>
 *   <tr><td>{@code int, long, float, double, byte, short}</td><td>{@link JsonPrimitive}</td><td>All numeric types stored as Number</td></tr>
 *   <tr><td>{@code String}</td><td>{@link JsonPrimitive}</td><td>Created via {@code new JsonPrimitive(String)}</td></tr>
 *   <tr><td>{@code List/Stream}</td><td>{@link JsonArray}</td><td>Preserves element order</td></tr>
 *   <tr><td>{@code Map}</td><td>{@link JsonObject}</td><td>Keys must be strings</td></tr>
 *   <tr><td>{@code null/empty}</td><td>{@link JsonNull}</td><td>Singleton {@link JsonNull#INSTANCE}</td></tr>
 * </table>
 *
 * <h2>Immutability Contract</h2>
 * <p>The modification methods never change their arguments:</p>
 * <ul>
 *   <li>{@link #set(JsonElement, String, JsonElement)} and {@link #remove(JsonElement, String)} return a new
 *       object</li>
 *   <li>{@link #mergeToMap(JsonElement, JsonElement, JsonElement)} and
 *       {@link #mergeToMap(JsonElement, JsonElement)} return a new object</li>
 *   <li>{@link #mergeToList(JsonElement, JsonElement)} returns a new array</li>
 * </ul>
 * <p><b>Shared values.</b> The new object or array holds the values of the given one, not copies of them, as
 * {@code SnakeYamlOps} does. A change takes as long as the outer object has fields, however deep the values below
 * are. The value that a method puts in is copied, so that a value that is put into several documents is not shared
 * between them. Trees are not meant to be changed after they were passed to an adapter: change a result only after a
 * {@link #convertTo(de.splatgames.aether.datafixers.api.dynamic.DynamicOps, Object)} with this adapter, which copies
 * every level. {@link #createMap(Stream)} and {@link #createList(Stream)} do not copy: their result holds the given
 * objects.</p>
 *
 * <h2>Error Handling</h2>
 * <p>Operations that may fail return {@link DataResult} instead of throwing exceptions:</p>
 * <ul>
 *   <li>Type mismatches result in {@link DataResult#error(String)} with descriptive messages</li>
 *   <li>Successful operations return {@link DataResult#success(Object)}</li>
 *   <li>Callers should check {@link DataResult#isSuccess()} or use {@link DataResult#result()}</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is fully thread-safe:</p>
 * <ul>
 *   <li>The singleton instance can be safely shared across threads</li>
 *   <li>All operations are stateless and side-effect free</li>
 *   <li>No internal mutable state exists</li>
 * </ul>
 *
 * <h2>Performance Considerations</h2>
 * <ul>
 *   <li>{@code set}, {@code remove} and the merge methods take time in the number of fields or elements of the outer
 *       object or array, plus the size of the value they put in; {@code convertTo} with this adapter copies every
 *       level</li>
 *   <li>Prefer batch modifications via {@link #createMap(Stream)} over repeated {@link #set} calls</li>
 *   <li>Stream-based operations are lazy and support short-circuiting</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see DynamicOps
 * @see de.splatgames.aether.datafixers.api.dynamic.Dynamic
 * @see JsonElement
 * @see DataResult
 * @since 0.1.0
 */
public final class GsonOps implements DynamicOps<JsonElement> {

    /**
     * The deepest nesting of lists and maps that {@link #convertTo(DynamicOps, Object)} follows: {@value}. A deeper
     * value is an {@link IllegalArgumentException} and not a {@link StackOverflowError}.
     *
     * @since 1.0.0
     */
    public static final int MAX_DEPTH = Conversions.MAX_DEPTH;

    /**
     * The most values that the copies of this class make again for arrays and objects that occur more than once in
     * their input: {@value}. A tree built in Java can hold one node in several places; each place after the first one
     * adds the values of the node. A copy that would make more values again, and an array or object that contains
     * itself, is an {@link IllegalArgumentException}, or an error result of the merge methods.
     *
     * @since 1.0.0
     */
    public static final int MAX_REPEATED_VALUES = Conversions.MAX_REPEATED_VALUES;

    /**
     * The most characters that the copies of this class make again for texts, numbers and binary values that occur
     * more than once in their input: {@value}. A tree built in Java can hold one node in several places; the copy
     * keeps one node for all of them, but a writer repeats its text at every place. Each place after the first one
     * adds the length of the text of the node, when that has at least {@link #MIN_COUNTED_TEXT} characters. A copy
     * that would repeat more is an {@link IllegalArgumentException}, or an error result of the merge methods.
     *
     * @since 1.0.0
     */
    public static final int MAX_REPEATED_TEXT = Conversions.MAX_REPEATED_TEXT;

    /**
     * The shortest text of a value that counts against {@link #MAX_REPEATED_TEXT}: {@value} characters. A shorter
     * value repeats at most this many characters at each of its places, and each place is a value of the input.
     *
     * @since 1.0.0
     */
    public static final int MIN_COUNTED_TEXT = Conversions.MIN_COUNTED_TEXT;

    /**
     * The singleton instance of {@code GsonOps}.
     *
     * <p>This instance should be used for all Gson JSON operations throughout the application.
     * It is immutable, stateless, and thread-safe, making it suitable for use in any context
     * including multi-threaded environments and dependency injection containers.</p>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Direct usage
     * JsonElement json = GsonOps.INSTANCE.createString("hello");
     *
     * // With Dynamic
     * Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, json);
     *
     * // With Codecs
     * DataResult<JsonElement> result = myCodec.encodeStart(GsonOps.INSTANCE, value);
     * }</pre>
     */
    public static final GsonOps INSTANCE = new GsonOps();

    /**
     * Private constructor to enforce singleton pattern.
     *
     * <p>This constructor is intentionally private to prevent instantiation from outside
     * the class. Use {@link #INSTANCE} to access the singleton instance.</p>
     *
     * <p>The singleton pattern is used because this class is stateless and all operations
     * are pure functions, making multiple instances unnecessary and wasteful.</p>
     */
    private GsonOps() {
        // Singleton - use INSTANCE
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the JSON null value, which represents the absence of a value in JSON.
     * This is the canonical "empty" value for the Gson format and is used when:</p>
     * <ul>
     *   <li>A field has no value</li>
     *   <li>A conversion cannot determine the appropriate type</li>
     *   <li>An optional value is absent</li>
     * </ul>
     *
     * @return {@link JsonNull#INSTANCE}, the singleton JSON null value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement empty() {
        return JsonNull.INSTANCE;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given JSON element represents a map/object structure.
     * In JSON/Gson terminology, this corresponds to a {@link JsonObject} which contains
     * key-value pairs where keys are always strings.</p>
     *
     * @param value the JSON element to check; must not be {@code null}
     * @return {@code true} if the value is a {@link JsonObject}, {@code false} otherwise
     *         (including for {@link JsonNull}, {@link JsonArray}, and {@link JsonPrimitive})
     */
    @Override
    public boolean isMap(@NotNull final JsonElement value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isJsonObject();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given JSON element represents a list/array structure.
     * In JSON/Gson terminology, this corresponds to a {@link JsonArray} which contains
     * an ordered sequence of elements.</p>
     *
     * @param value the JSON element to check; must not be {@code null}
     * @return {@code true} if the value is a {@link JsonArray}, {@code false} otherwise
     *         (including for {@link JsonNull}, {@link JsonObject}, and {@link JsonPrimitive})
     */
    @Override
    public boolean isList(@NotNull final JsonElement value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isJsonArray();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given JSON element represents a string value.
     * In Gson, strings are stored as {@link JsonPrimitive} instances with the
     * {@link JsonPrimitive#isString()} property set to {@code true}.</p>
     *
     * @param value the JSON element to check; must not be {@code null}
     * @return {@code true} if the value is a {@link JsonPrimitive} containing a string,
     *         {@code false} otherwise (including for numeric and boolean primitives)
     */
    @Override
    public boolean isString(@NotNull final JsonElement value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given JSON element represents a numeric value.
     * In Gson, numbers are stored as {@link JsonPrimitive} instances with the
     * {@link JsonPrimitive#isNumber()} property set to {@code true}. This includes
     * all numeric types: integers, longs, floats, doubles, bytes, and shorts.</p>
     *
     * @param value the JSON element to check; must not be {@code null}
     * @return {@code true} if the value is a {@link JsonPrimitive} containing a number,
     *         {@code false} otherwise (including for string and boolean primitives)
     */
    @Override
    public boolean isNumber(@NotNull final JsonElement value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given JSON element represents a boolean value.
     * In Gson, booleans are stored as {@link JsonPrimitive} instances with the
     * {@link JsonPrimitive#isBoolean()} property set to {@code true}.</p>
     *
     * @param value the JSON element to check; must not be {@code null}
     * @return {@code true} if the value is a {@link JsonPrimitive} containing a boolean,
     *         {@code false} otherwise (including for string and numeric primitives)
     */
    @Override
    public boolean isBoolean(@NotNull final JsonElement value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON string primitive from the given string value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isString()}.</p>
     *
     * @param value the string value to wrap; must not be {@code null}
     * @return a new {@link JsonPrimitive} containing the string value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createString(@NotNull final String value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given integer value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isNumber()}
     * and the value can be retrieved via {@link JsonPrimitive#getAsInt()}.</p>
     *
     * @param value the integer value to wrap
     * @return a new {@link JsonPrimitive} containing the integer value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createInt(final int value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given long value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isNumber()}
     * and the value can be retrieved via {@link JsonPrimitive#getAsLong()}.</p>
     *
     * <p><strong>Note:</strong> JSON does not distinguish between integer and long types.
     * Very large long values may lose precision when serialized to JSON text and parsed
     * by other JSON libraries.</p>
     *
     * @param value the long value to wrap
     * @return a new {@link JsonPrimitive} containing the long value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createLong(final long value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given float value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isNumber()}
     * and the value can be retrieved via {@link JsonPrimitive#getAsFloat()}.</p>
     *
     * <p><strong>Note:</strong> Special float values ({@link Float#NaN},
     * {@link Float#POSITIVE_INFINITY}, {@link Float#NEGATIVE_INFINITY}) are not valid
     * JSON and may cause issues during serialization.</p>
     *
     * @param value the float value to wrap
     * @return a new {@link JsonPrimitive} containing the float value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createFloat(final float value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given double value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isNumber()}
     * and the value can be retrieved via {@link JsonPrimitive#getAsDouble()}.</p>
     *
     * <p><strong>Note:</strong> Special double values ({@link Double#NaN},
     * {@link Double#POSITIVE_INFINITY}, {@link Double#NEGATIVE_INFINITY}) are not valid
     * JSON and may cause issues during serialization.</p>
     *
     * @param value the double value to wrap
     * @return a new {@link JsonPrimitive} containing the double value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createDouble(final double value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given byte value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isNumber()}.
     * The byte is stored as a {@link Number} and can be retrieved via
     * {@link JsonPrimitive#getAsByte()}.</p>
     *
     * <p><strong>Note:</strong> JSON does not have a dedicated byte type. The value is
     * stored as a generic number and type information may be lost during round-trips
     * through JSON text serialization.</p>
     *
     * @param value the byte value to wrap
     * @return a new {@link JsonPrimitive} containing the byte value as a number;
     *         never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createByte(final byte value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given short value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isNumber()}.
     * The short is stored as a {@link Number} and can be retrieved via
     * {@link JsonPrimitive#getAsShort()}.</p>
     *
     * <p><strong>Note:</strong> JSON does not have a dedicated short type. The value is
     * stored as a generic number and type information may be lost during round-trips
     * through JSON text serialization.</p>
     *
     * @param value the short value to wrap
     * @return a new {@link JsonPrimitive} containing the short value as a number;
     *         never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createShort(final short value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON boolean primitive from the given boolean value. The resulting
     * {@link JsonPrimitive} will return {@code true} for {@link JsonPrimitive#isBoolean()}
     * and the value can be retrieved via {@link JsonPrimitive#getAsBoolean()}.</p>
     *
     * @param value the boolean value to wrap
     * @return a new {@link JsonPrimitive} containing the boolean value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createBoolean(final boolean value) {
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON numeric primitive from the given {@link Number} value. This
     * method accepts any {@link Number} subclass and stores it directly in the primitive.
     * The resulting {@link JsonPrimitive} will return {@code true} for
     * {@link JsonPrimitive#isNumber()}.</p>
     *
     * <p>This is the most flexible numeric creation method and preserves the exact
     * {@link Number} type internally, though JSON serialization may normalize the
     * representation.</p>
     *
     * @param value the number value to wrap; must not be {@code null}
     * @return a new {@link JsonPrimitive} containing the number value; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createNumeric(@NotNull final Number value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return new JsonPrimitive(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the string value from a JSON element. This operation succeeds only if
     * the input is a {@link JsonPrimitive} that contains a string value.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link JsonPrimitive}</li>
     *   <li>{@link JsonPrimitive#isString()} returns {@code true}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link JsonPrimitive} (e.g., array, object, null)</li>
     *   <li>Input is a primitive but contains a number or boolean</li>
     * </ul>
     *
     * @param input the JSON element to extract the string from; must not be {@code null}
     * @return a {@link DataResult} containing the string value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<String> getStringValue(@NotNull final JsonElement input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isJsonPrimitive()) {
            return DataResult.error("Not a primitive: " + kindOf(input));
        }
        final JsonPrimitive primitive = input.getAsJsonPrimitive();
        if (!primitive.isString()) {
            return DataResult.error("Not a string: " + kindOf(input));
        }
        return DataResult.success(primitive.getAsString());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the numeric value from a JSON element. This operation succeeds only if
     * the input is a {@link JsonPrimitive} that contains a numeric value.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link JsonPrimitive}</li>
     *   <li>{@link JsonPrimitive#isNumber()} returns {@code true}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link JsonPrimitive} (e.g., array, object, null)</li>
     *   <li>Input is a primitive but contains a string or boolean</li>
     * </ul>
     *
     * <p>The returned {@link Number} preserves the original numeric type where possible,
     * allowing callers to use type-specific accessors like {@link Number#intValue()} or
     * {@link Number#doubleValue()}.</p>
     *
     * @param input the JSON element to extract the number from; must not be {@code null}
     * @return a {@link DataResult} containing the number value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Number> getNumberValue(@NotNull final JsonElement input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isJsonPrimitive()) {
            return DataResult.error("Not a primitive: " + kindOf(input));
        }
        final JsonPrimitive primitive = input.getAsJsonPrimitive();
        if (!primitive.isNumber()) {
            return DataResult.error("Not a number: " + kindOf(input));
        }
        return DataResult.success(primitive.getAsNumber());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the boolean value from a JSON element. This operation succeeds only if
     * the input is a {@link JsonPrimitive} that contains a boolean value.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link JsonPrimitive}</li>
     *   <li>{@link JsonPrimitive#isBoolean()} returns {@code true}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link JsonPrimitive} (e.g., array, object, null)</li>
     *   <li>Input is a primitive but contains a string or number</li>
     * </ul>
     *
     * @param input the JSON element to extract the boolean from; must not be {@code null}
     * @return a {@link DataResult} containing the boolean value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Boolean> getBooleanValue(@NotNull final JsonElement input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isJsonPrimitive()) {
            return DataResult.error("Not a primitive: " + kindOf(input));
        }
        final JsonPrimitive primitive = input.getAsJsonPrimitive();
        if (!primitive.isBoolean()) {
            return DataResult.error("Not a boolean: " + kindOf(input));
        }
        return DataResult.success(primitive.getAsBoolean());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty JSON array. This is the canonical way to create an empty
     * list structure in the Gson format.</p>
     *
     * @return a new empty {@link JsonArray}; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement emptyList() {
        return new JsonArray();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON array containing all elements from the provided stream.
     * Elements are added to the array in encounter order. The stream is consumed
     * completely by this operation.</p>
     *
     * <p><strong>Note:</strong> {@code null} elements in the stream will be added
     * as-is, which may cause issues. Ensure the stream contains only valid
     * {@link JsonElement} instances.</p>
     *
     * <p>The result holds the given elements themselves, not copies. This is the way to build a
     * large list without copying it.</p>
     *
     * @param values a stream of JSON elements to include in the array; must not be
     *               {@code null}; may be empty
     * @return a new {@link JsonArray} containing all stream elements in order;
     *         never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createList(@NotNull final Stream<JsonElement> values) {
        Preconditions.checkNotNull(values, "values must not be null");
        final JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the elements of a JSON array as a stream. This operation succeeds only
     * if the input is a {@link JsonArray}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link JsonArray} (including empty arrays)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link JsonArray} (e.g., object, primitive, null)</li>
     * </ul>
     *
     * <p>The returned stream provides sequential access to array elements in order.
     * The stream does not support parallel processing.</p>
     *
     * @param input the JSON element to extract array elements from; must not be {@code null}
     * @return a {@link DataResult} containing a stream of array elements on success,
     *         or an error message if the input is not an array; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Stream<JsonElement>> getList(@NotNull final JsonElement input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isJsonArray()) {
            return DataResult.error("Not an array: " + kindOf(input));
        }
        final JsonArray array = input.getAsJsonArray();
        return DataResult.success(StreamSupport.stream(array.spliterator(), false));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new array by appending a value to an existing array. This operation
     * creates a new input array to preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input list is a {@link JsonArray}</li>
     *   <li>Input list is {@link JsonNull} (treated as empty array)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input list is not an array or null (e.g., object, primitive)</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original list is never modified. The result is a new
     * list that holds the elements of the given one, not copies of them, and a copy of the value. See the class
     * documentation on shared values.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param list  the array to append to; must not be {@code null}; may be
     *              {@link JsonNull} (treated as empty array)
     * @param value the value to append; must not be {@code null}
     * @return a {@link DataResult} containing the new array with the appended value,
     *         or an error message if the list is not valid; never {@code null};
     *         a copy beyond the limits is an error result
     */
    @NotNull
    @Override
    public DataResult<JsonElement> mergeToList(@NotNull final JsonElement list,
                                               @NotNull final JsonElement value) {
        Preconditions.checkNotNull(list, "list must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!list.isJsonArray() && !list.isJsonNull()) {
            return DataResult.error("Not an array: " + kindOf(list));
        }
        try {
            final JsonArray result = list.isJsonNull() ? new JsonArray() : shallowCopy(list.getAsJsonArray());
            result.add(copy(value, 1));
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty JSON object. This is the canonical way to create an empty
     * map structure in the Gson format.</p>
     *
     * @return a new empty {@link JsonObject}; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement emptyMap() {
        return new JsonObject();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new JSON object from a stream of key-value pairs. Keys must be
     * JSON string primitives; entries with {@code null} keys are skipped.</p>
     *
     * <p><b>Key Handling</b></p>
     * <ul>
     *   <li>Keys are converted to strings via {@link JsonElement#getAsString()}</li>
     *   <li>Entries with {@code null} keys are silently skipped</li>
     *   <li>Duplicate keys result in the last value being retained</li>
     * </ul>
     *
     * <p><b>Value Handling</b></p>
     * <ul>
     *   <li>{@code null} values are converted to {@link JsonNull#INSTANCE}</li>
     *   <li>All other values are added as-is: the result holds the given objects, not copies</li>
     * </ul>
     *
     * @param entries a stream of key-value pairs; must not be {@code null}; may be empty
     * @return a new {@link JsonObject} containing all valid entries; never {@code null}
     */
    @NotNull
    @Override
    public JsonElement createMap(@NotNull final Stream<Pair<JsonElement, JsonElement>> entries) {
        Preconditions.checkNotNull(entries, "entries must not be null");
        final JsonObject object = new JsonObject();
        entries.forEach(pair -> {
            final JsonElement keyElement = pair.first();
            final JsonElement valueElement = pair.second();
            if (keyElement == null) {
                return; // Skip entries with null keys
            }
            final String key = keyElement.getAsString();
            object.add(key, valueElement != null ? valueElement : JsonNull.INSTANCE);
        });
        return object;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the entries of a JSON object as a stream of key-value pairs. This
     * operation succeeds only if the input is a {@link JsonObject}.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link JsonObject} (including empty objects)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link JsonObject} (e.g., array, primitive, null)</li>
     * </ul>
     *
     * <p>Each entry in the returned stream has:</p>
     * <ul>
     *   <li>Key: a {@link JsonPrimitive} containing the field name as a string</li>
     *   <li>Value: the field's {@link JsonElement} value</li>
     * </ul>
     *
     * @param input the JSON element to extract object entries from; must not be {@code null}
     * @return a {@link DataResult} containing a stream of key-value pairs on success,
     *         or an error message if the input is not an object; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Stream<Pair<JsonElement, JsonElement>>> getMapEntries(
            @NotNull final JsonElement input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!input.isJsonObject()) {
            return DataResult.error("Not an object: " + kindOf(input));
        }
        final JsonObject object = input.getAsJsonObject();
        return DataResult.success(
                object.entrySet().stream()
                        .map(entry -> Pair.of(
                                new JsonPrimitive(entry.getKey()),
                                entry.getValue()
                        ))
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object by adding or updating a key-value pair in an existing map.
     * This operation creates a new input map to preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input map is a {@link JsonObject}</li>
     *   <li>Input map is {@link JsonNull} (treated as empty object)</li>
     *   <li>Key is a {@link JsonPrimitive} containing a string</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input map is not an object or null (e.g., array, primitive)</li>
     *   <li>Key is not a string primitive</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original map is never modified. The result is a new
     * map that holds the values of the given one, not copies of them, and a copy of the value. See the class
     * documentation on shared values.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param map   the object to add the entry to; must not be {@code null}; may be
     *              {@link JsonNull} (treated as empty object)
     * @param key   the key for the entry; must not be {@code null}; must be a string primitive
     * @param value the value for the entry; must not be {@code null}
     * @return a {@link DataResult} containing the new object with the added entry,
     *         or an error message if parameters are invalid; never {@code null};
     *         a copy beyond the limits is an error result
     */
    @NotNull
    @Override
    public DataResult<JsonElement> mergeToMap(@NotNull final JsonElement map,
                                              @NotNull final JsonElement key,
                                              @NotNull final JsonElement value) {
        Preconditions.checkNotNull(map, "map must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!map.isJsonObject() && !map.isJsonNull()) {
            return DataResult.error("Not an object: " + kindOf(map));
        }
        if (!key.isJsonPrimitive() || !key.getAsJsonPrimitive().isString()) {
            return DataResult.error("Key is not a string: " + kindOf(key));
        }
        try {
            final JsonObject result = map.isJsonNull() ? new JsonObject() : shallowCopy(map.getAsJsonObject());
            result.add(key.getAsString(), copy(value, 1));
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object by merging all entries from a second object into a copy
     * of the first object. This operation creates a new outer object or list of the first map to
     * preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Both inputs are {@link JsonObject} instances</li>
     *   <li>Either input may be {@link JsonNull} (treated as empty object)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>First input is not an object or null</li>
     *   <li>Second input is not an object or null</li>
     * </ul>
     *
     * <p><b>Merge Behavior</b></p>
     * <ul>
     *   <li>Entries from the second object override entries with the same key in the first</li>
     *   <li>Entries unique to either object are included in the result</li>
     *   <li>Order is not guaranteed (depends on {@link JsonObject} implementation)</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> Neither input object is modified. The result is a new
     * map that holds the values of the first one, not copies of them, and copies of the values of the second one.
     * See the class documentation on shared values.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param map   the base object; must not be {@code null}; may be {@link JsonNull}
     * @param other the object to merge into the base; must not be {@code null}; may be
     *              {@link JsonNull}
     * @return a {@link DataResult} containing the merged object, or an error message
     *         if either input is invalid; never {@code null};
     *         a copy beyond the limits is an error result
     */
    @NotNull
    @Override
    public DataResult<JsonElement> mergeToMap(@NotNull final JsonElement map,
                                              @NotNull final JsonElement other) {
        Preconditions.checkNotNull(map, "map must not be null");
        Preconditions.checkNotNull(other, "other must not be null");
        if (!map.isJsonObject() && !map.isJsonNull()) {
            return DataResult.error("First argument is not an object: " + kindOf(map));
        }
        if (!other.isJsonObject() && !other.isJsonNull()) {
            return DataResult.error("Second argument is not an object: " + kindOf(other));
        }
        try {
            final JsonObject result = map.isJsonNull() ? new JsonObject() : shallowCopy(map.getAsJsonObject());
            if (!other.isJsonNull()) {
                for (final Map.Entry<String, JsonElement> entry : other.getAsJsonObject().entrySet()) {
                    result.add(entry.getKey(), copy(entry.getValue(), 1));
                }
            }
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Retrieves a field value from a JSON object by key. Returns {@code null} if
     * the input is not an object or the key does not exist.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>Returns the field value if the input is a {@link JsonObject} containing the key</li>
     *   <li>Returns {@code null} if the input is not a {@link JsonObject}</li>
     *   <li>Returns {@code null} if the key does not exist in the object</li>
     * </ul>
     *
     * <p><strong>Note:</strong> This method does not distinguish between a missing key
     * and a key mapped to {@link JsonNull}. Use {@link #has(JsonElement, String)} to
     * check for key existence when this distinction matters.</p>
     *
     * @param input the JSON element to retrieve the field from; must not be {@code null}
     * @param key   the field name to retrieve; must not be {@code null}
     * @return the field value if found, or {@code null} if not found or input is not an object
     */
    @Override
    @Nullable
    public JsonElement get(@NotNull final JsonElement input, @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!input.isJsonObject()) {
            return null;
        }
        final JsonObject object = input.getAsJsonObject();
        if (!object.has(key)) {
            return null;
        }
        return object.get(key);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object with a field set to the specified value. This operation
     * creates a new input to preserve immutability.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>If input is a {@link JsonObject}: creates a new object with its fields and sets the field</li>
     *   <li>If input is not a {@link JsonObject}: creates a new object with just the field</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is an object, the result is a new object that holds the values of its other fields, not copies of them.
     * The new value is copied, so a value that is set in several documents is not shared between them.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param input    the JSON element to set the field on; must not be {@code null}
     * @param key      the field name to set; must not be {@code null}
     * @param newValue the value to set; must not be {@code null}
     * @return a new {@link JsonObject} with the field set; never {@code null}
     * @throws IllegalArgumentException if a copy goes beyond {@link #MAX_DEPTH} or {@link #MAX_REPEATED_VALUES}, or
     *                                  if a list or map contains itself
     */
    @NotNull
    @Override
    public JsonElement set(@NotNull final JsonElement input,
                           @NotNull final String key,
                           @NotNull final JsonElement newValue) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        Preconditions.checkNotNull(newValue, "newValue must not be null");
        if (!input.isJsonObject()) {
            final JsonObject result = new JsonObject();
            result.add(key, copy(newValue, 1));
            return result;
        }
        final JsonObject result = shallowCopy(input.getAsJsonObject());
        result.add(key, copy(newValue, 1));
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new object with a field removed. This operation creates a new object, so that
     * the input stays as it is.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>If input is a {@link JsonObject}: creates a new object with its fields and removes the field</li>
     *   <li>If input is not a {@link JsonObject}: returns the input unchanged</li>
     *   <li>If the key does not exist: returns a new object with the same fields</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is an object, the result is a new object that holds the values of its other fields, not copies of
     * them.</p>
     *
     * <p><strong>Limits:</strong> the copies follow at most {@link #MAX_DEPTH} levels of lists and maps, counting the
     * one that a value is put into, and make at most {@link #MAX_REPEATED_VALUES} values again for lists and maps that
     * occur more than once. They need no more stack for deep data than for flat data.</p>
     *
     * @param input the JSON element to remove the field from; must not be {@code null}
     * @param key   the field name to remove; must not be {@code null}
     * @return a {@link JsonElement} with the field removed (or unchanged if not applicable);
     *         never {@code null}
     * @throws IllegalArgumentException if a copy goes beyond {@link #MAX_DEPTH} or {@link #MAX_REPEATED_VALUES}, or
     *                                  if a list or map contains itself
     */
    @NotNull
    @Override
    public JsonElement remove(@NotNull final JsonElement input, @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!input.isJsonObject()) {
            return input;
        }
        final JsonObject result = shallowCopy(input.getAsJsonObject());
        result.remove(key);
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Checks whether a JSON object contains a field with the specified key.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>Returns {@code true} if input is a {@link JsonObject} and contains the key</li>
     *   <li>Returns {@code false} if input is not a {@link JsonObject}</li>
     *   <li>Returns {@code false} if the key does not exist</li>
     * </ul>
     *
     * <p><strong>Note:</strong> This method returns {@code true} even if the key is
     * mapped to {@link JsonNull}. It only checks for key existence, not value validity.</p>
     *
     * @param input the JSON element to check; must not be {@code null}
     * @param key   the field name to check for; must not be {@code null}
     * @return {@code true} if the input is an object containing the key, {@code false} otherwise
     */
    @Override
    public boolean has(@NotNull final JsonElement input, @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!input.isJsonObject()) {
            return false;
        }
        return input.getAsJsonObject().has(key);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Converts data from another {@link DynamicOps} format to Gson {@link JsonElement}.
     * This method recursively converts all nested structures, handling primitives, lists,
     * and maps appropriately.</p>
     *
     * <p>If the source has the same format, the result is an independent copy in which every value
     * stays as it is.</p>
     *
     * <p>A value that is not null never becomes null: if it has no counterpart, the conversion
     * fails.</p>
     *
     * <p><b>Conversion Process</b></p>
     * <p>The conversion attempts to identify the input type in the following order:</p>
     * <ol>
     *   <li><strong>Boolean:</strong> If {@link DynamicOps#getBooleanValue} succeeds,
     *       creates a {@link JsonPrimitive} with the boolean value</li>
     *   <li><strong>Number:</strong> If {@link DynamicOps#getNumberValue} succeeds,
     *       creates a {@link JsonPrimitive} with the numeric value</li>
     *   <li><strong>String:</strong> If {@link DynamicOps#getStringValue} succeeds,
     *       creates a {@link JsonPrimitive} with the string value</li>
     *   <li><strong>List:</strong> If {@link DynamicOps#getList} succeeds,
     *       creates a {@link JsonArray} with recursively converted elements</li>
     *   <li><strong>Map:</strong> If {@link DynamicOps#getMapEntries} succeeds,
     *       creates a {@link JsonObject} with recursively converted entries</li>
     *   <li><strong>Null:</strong> The null of the source format becomes {@link JsonNull#INSTANCE}</li>
     *   <li><strong>Anything else:</strong> Throws an {@link IllegalArgumentException} that names
     *       the class of the value</li>
     * </ol>
     *
     * <p><b>Edge Cases</b></p>
     * <ul>
     *   <li>Map entries with {@code null} keys are skipped</li>
     *   <li>Map entries with {@code null} values are converted to {@link JsonNull}</li>
     *   <li>Empty collections are preserved as empty arrays/objects</li>
     * </ul>
     *
     * <p><b>Limits</b></p>
     * <p>The conversion follows at most {@link #MAX_DEPTH} levels of lists and maps, without recursion, so it needs no
     * deep stack. A list or map that occurs more than once in the input is converted at each place; a tree built in
     * Java can hold one node in many places, as YAML aliases do, and such repeats make at most
     * {@link #MAX_REPEATED_VALUES} values again. A list or map that contains itself is refused. A text or binary value
     * that occurs more than once is converted once, and repeats at most {@code 10,000,000} characters.</p>
     *
     * @param sourceOps the {@link DynamicOps} instance for the source format; must not be
     *                  {@code null}
     * @param input     the value to convert from the source format; must not be {@code null}
     * @param <U>       the type parameter of the source format
     * @return the converted {@link JsonElement}; never {@code null}; {@link JsonNull#INSTANCE} if the input
     *         is the null of its format
     * @throws IllegalArgumentException if the input or a value in it has no counterpart in this format, or if lists and
     *                                  maps in it are nested deeper than {@link #MAX_DEPTH}, or if a limit for repeated
     *                                  values is reached
     */
    @NotNull
    @Override
    public <U> JsonElement convertTo(@NotNull final DynamicOps<U> sourceOps,
                                     @NotNull final U input) {
        Preconditions.checkNotNull(sourceOps, "sourceOps must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        if (sourceOps instanceof GsonOps && !Conversions.isNull(sourceOps, input)) {
            return copy((JsonElement) input, 0); // Same format: keep every value as it is
        }
        return Conversions.convert(sourceOps, input, this);
    }

    /**
     * Copies an object without its values: the result is a new object with the same fields, whose values are the
     * values of the given object. A change of the result leaves the given object as it is, which is all that
     * {@code set}, {@code remove} and the merge methods need, and it costs no walk over the values.
     *
     * @param object the object
     * @return the new object; never {@code null}
     */
    @NotNull
    private static JsonObject shallowCopy(@NotNull final JsonObject object) {
        final JsonObject copy = new JsonObject();
        for (final Map.Entry<String, JsonElement> entry : object.entrySet()) {
            copy.add(entry.getKey(), entry.getValue());
        }
        return copy;
    }

    /**
     * Copies an array without its elements: the result is a new array with the same elements.
     *
     * @param array the array
     * @return the new array; never {@code null}
     */
    @NotNull
    private static JsonArray shallowCopy(@NotNull final JsonArray array) {
        final JsonArray copy = new JsonArray(array.size());
        copy.addAll(array);
        return copy;
    }

    /**
     * Copies a tree of the same format, at most {@link #MAX_DEPTH} arrays and objects deep, with {@link TreeCopy}.
     *
     * <p>The copy needs no more stack for a deep tree than for a flat one. An array or object that occurs more than
     * once is copied once per place, up to {@link #MAX_REPEATED_VALUES} values in all; one that contains itself is
     * refused.</p>
     *
     * @param value the tree
     * @param depth the number of arrays and objects around it
     * @return the copy
     * @throws IllegalArgumentException if arrays and objects are nested deeper than {@link #MAX_DEPTH}, if one of them
     *                                  contains itself, or if the ones that occur more than once would make more than
     *                                  {@link #MAX_REPEATED_VALUES} values again
     */
    @NotNull
    private static JsonElement copy(@NotNull final JsonElement value, final int depth) {
        return TreeCopy.copy(SHAPE, value, depth);
    }

    /**
     * The objects and arrays of Gson, as {@link TreeCopy} needs them. Primitives and {@link JsonNull} cannot be
     * changed, so they are kept.
     */
    private static final TreeCopy.Shape<JsonElement> SHAPE = new TreeCopy.Shape<>() {

        @Override
        public boolean isObject(@NotNull final JsonElement node) {
            return node.isJsonObject();
        }

        @Override
        public boolean isArray(@NotNull final JsonElement node) {
            return node.isJsonArray();
        }

        @NotNull
        @Override
        public Iterator<Map.Entry<String, JsonElement>> fields(@NotNull final JsonElement object) {
            return object.getAsJsonObject().entrySet().iterator();
        }

        @NotNull
        @Override
        public Iterator<JsonElement> elements(@NotNull final JsonElement array) {
            return array.getAsJsonArray().iterator();
        }

        @NotNull
        @Override
        public JsonElement newObject() {
            return new JsonObject();
        }

        @NotNull
        @Override
        public JsonElement newArray() {
            return new JsonArray();
        }

        @Override
        public void put(@NotNull final JsonElement object, @NotNull final String key,
                        @NotNull final JsonElement value) {
            object.getAsJsonObject().add(key, value);
        }

        @Override
        public void add(@NotNull final JsonElement array, @NotNull final JsonElement value) {
            array.getAsJsonArray().add(value);
        }

        @NotNull
        @Override
        public JsonElement leaf(@NotNull final JsonElement node) {
            return node;
        }

        @Nullable
        @Override
        public Object scalar(@NotNull final JsonElement node) {
            if (!node.isJsonPrimitive()) {
                return null;
            }
            final JsonPrimitive primitive = node.getAsJsonPrimitive();
            if (primitive.isString()) {
                return primitive.getAsString();
            }
            return primitive.isNumber() ? primitive.getAsNumber() : null;
        }
    };

    /**
     * Names the kind of a value for an error message.
     *
     * <p>Messages name the kind and not the content: text for a large object or array would cost time and memory in
     * proportion to its size for every failed check, and the content can be private.</p>
     *
     * @param value the value
     * @return {@code "null"}, {@code "object"}, {@code "array"}, {@code "boolean"}, {@code "number"} or
     *         {@code "string"}
     */
    @NotNull
    private static String kindOf(@NotNull final JsonElement value) {
        if (value.isJsonObject()) {
            return "object";
        }
        if (value.isJsonArray()) {
            return "array";
        }
        if (value.isJsonPrimitive()) {
            final JsonPrimitive primitive = value.getAsJsonPrimitive();
            if (primitive.isBoolean()) {
                return "boolean";
            }
            return primitive.isNumber() ? "number" : "string";
        }
        return "null";
    }

    /**
     * Returns a string representation of this {@code DynamicOps} instance.
     *
     * <p>This method returns a fixed string identifying the implementation, useful for
     * debugging, logging, and error messages.</p>
     *
     * @return the string {@code "GsonOps"}; never {@code null}
     */
    @Override
    @NotNull
    public String toString() {
        return "GsonOps";
    }
}
