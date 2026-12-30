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

import com.google.common.base.Preconditions;
import com.google.common.collect.Maps;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.internal.SharedReads;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.internal.Repeats;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * A {@link DynamicOps} implementation for SnakeYAML's native Java type representation.
 *
 * <p>This class provides format-agnostic data manipulation capabilities for SnakeYAML's
 * data model, enabling the Aether Datafixers system to read, write, and transform YAML
 * data without coupling application code to YAML-specific parsing details. It serves as
 * the bridge between the abstract data fixer operations and SnakeYAML's native Java
 * object representation.</p>
 *
 * <p>Unlike JSON libraries (Gson, Jackson) that use custom node types, SnakeYAML represents
 * parsed YAML data as standard Java types: {@link Map}, {@link List}, {@link String},
 * {@link Number}, {@link Boolean}, and {@code null}. This implementation adapts these
 * native types to the {@link DynamicOps} interface.</p>
 *
 * <h2>Design Pattern</h2>
 * <p>This class implements the Singleton pattern. Use {@link #INSTANCE} for all operations.
 * The singleton design is appropriate because:</p>
 * <ul>
 *   <li>The class maintains no mutable state</li>
 *   <li>All operations are purely functional transformations</li>
 *   <li>A single instance reduces memory overhead and GC pressure</li>
 *   <li>Native Java types require no library-specific configuration</li>
 * </ul>
 *
 * <h2>Loaded Data</h2>
 * <p>Pass everything that SnakeYAML loaded through {@link #wrap(Object)} before other code uses it. The copy that
 * {@code wrap} makes replaces {@code null}, turns keys into strings and copies the lists and maps once, within the
 * limit {@link #MAX_DEPTH}. A list or map behind several aliases is copied once, and the copy takes all places of
 * the aliases. A conversion to another format applies the same limits to data that did not pass through
 * {@code wrap}; codecs and error messages read such data as it is.</p>
 * <p>A codec or a type of this library reads a list or map once for each of its places, and builds a value for each.
 * Before it reads SnakeYAML data, wrapped or not, it counts the values at all places, and it returns an error result
 * if the values read again would exceed {@link #MAX_REPEATED_VALUES} and {@link #MAX_REPEAT_FACTOR}, the limits of a
 * conversion into Gson or Jackson, if lists and maps are nested deeper than {@link #MAX_DEPTH}, or if a list, map or
 * set contains itself, as such a conversion refuses them too.</p>
 *
 * <h2>Lists and Maps in Several Places</h2>
 * <p>{@link #wrap(Object)}, the copies that {@link #set}, {@link #mergeToList} and the {@code mergeToMap} methods
 * make, and a conversion into this format copy each list, map or set of their input once, told apart by identity. A
 * list or map that occurs several times in the input, through YAML aliases or because a fix or a tree built in Java
 * put one object into many places, occurs as one object several times in the result, never as the object of the
 * input. A change to it in place shows in all its places.</p>
 * <p>{@link #unwrap(Object)}, which makes the plain objects for {@code Yaml.dump}, instead gives each place a copy of
 * its own while the copies make at most {@link #MAX_REPEATED_VALUES} values again, or {@link #MAX_REPEAT_FACTOR}
 * times the values that occur once, counted before anything is copied. {@code Yaml.dump} then writes the data in full
 * at each place, and {@code Yaml.load} with its default options reads it again. Beyond these limits, as with nested
 * aliases, {@code unwrap} keeps one copy for all places, and SnakeYAML writes it once with an anchor and then
 * aliases. A writer for a format without aliases, such as JSON, writes it in full at each place. A conversion into
 * Gson or Jackson makes a copy for each place, within the same limits, and refuses data beyond them.</p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Basic Parsing and Wrapping</h3>
 * <pre>{@code
 * // Parse YAML using SnakeYAML
 * Yaml yaml = new Yaml();
 * Object data = SnakeYamlOps.wrap(yaml.load(yamlString)); // null values and keys that are no strings
 *
 * // Create a Dynamic for manipulation
 * Dynamic<Object> dynamic = new Dynamic<>(SnakeYamlOps.INSTANCE, data);
 *
 * // Access nested fields. getOrEmpty is safe if one is missing: get returns null then
 * Optional<String> name = dynamic.getOrEmpty("player").getOrEmpty("name").asString().result();
 *
 * // Transform data
 * Dynamic<Object> updated = dynamic.set("version", dynamic.createInt(2));
 * }</pre>
 *
 * <h3>Encoding and Decoding with Codecs</h3>
 * <pre>{@code
 * // Encode a value to YAML-compatible format
 * DataResult<Object> encoded = playerCodec.encodeStart(SnakeYamlOps.INSTANCE, player);
 *
 * // Decode YAML data to a typed value
 * DataResult<Player> decoded = playerCodec.parse(SnakeYamlOps.INSTANCE, yamlData);
 *
 * // Serialize to YAML string
 * encoded.result().ifPresent(data -> {
 *     Yaml yaml = new Yaml();
 *     String yamlString = yaml.dump(SnakeYamlOps.unwrap(data));
 * });
 * }</pre>
 *
 * <h3>Format Conversion</h3>
 * <pre>{@code
 * // Convert from Gson JSON to SnakeYAML native types
 * Object yamlData = SnakeYamlOps.INSTANCE.convertTo(GsonOps.INSTANCE, jsonElement);
 *
 * // Convert from SnakeYAML to Jackson JSON
 * JsonNode jacksonNode = JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, yamlData);
 *
 * // Round-trip: YAML -> JSON -> YAML
 * JsonElement json = GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, yamlData);
 * Object backToYaml = SnakeYamlOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);
 * }</pre>
 *
 * <h2>Type Mapping</h2>
 * <p>The following table shows how abstract/Java types map to SnakeYAML's native representation:</p>
 * <table class="striped">
 *   <caption>Type Mapping between Abstract Types and SnakeYAML Native Types</caption>
 *   <tr><th>Abstract Type</th><th>SnakeYAML Native Type</th><th>Notes</th></tr>
 *   <tr><td>{@code boolean}</td><td>{@link Boolean}</td><td>Java boxed boolean</td></tr>
 *   <tr><td>{@code int}</td><td>{@link Integer}</td><td>Java boxed integer</td></tr>
 *   <tr><td>{@code long}</td><td>{@link Long}</td><td>Java boxed long</td></tr>
 *   <tr><td>{@code float}</td><td>{@link Float}</td><td>Java boxed float</td></tr>
 *   <tr><td>{@code double}</td><td>{@link Double}</td><td>Java boxed double</td></tr>
 *   <tr><td>{@code byte}</td><td>{@link Byte}</td><td>Java boxed byte</td></tr>
 *   <tr><td>{@code short}</td><td>{@link Short}</td><td>Java boxed short</td></tr>
 *   <tr><td>{@code String}</td><td>{@link String}</td><td>Standard Java string</td></tr>
 *   <tr><td>{@code List/Stream}</td><td>{@link ArrayList}</td><td>Preserves element order; mutable internally</td></tr>
 *   <tr><td>{@code Map}</td><td>{@link LinkedHashMap}</td><td>Preserves insertion order; string keys only</td></tr>
 *   <tr><td>{@code null/empty}</td><td>{@link #NULL} sentinel</td><td>Singleton marker object; use {@link #unwrap(Object)} for serialization</td></tr>
 * </table>
 *
 * <h2>SnakeYAML-Specific Considerations</h2>
 * <p>Working with SnakeYAML's native types requires awareness of several characteristics:</p>
 * <ul>
 *   <li><strong>Mutable Collections:</strong> SnakeYAML produces mutable {@link ArrayList} and
 *       {@link LinkedHashMap} instances. This implementation copies the level it changes and
 *       the value it inserts.</li>
 *   <li><strong>Null Representation:</strong> YAML's {@code null} and {@code ~} values are
 *       represented by the {@link #NULL} sentinel object. Use {@link #wrap(Object)} after parsing
 *       YAML with SnakeYAML to convert Java {@code null} to the sentinel, and {@link #unwrap(Object)}
 *       before serializing to convert back.</li>
 *   <li><strong>Number Types:</strong> SnakeYAML preserves the specific numeric type from the
 *       YAML source (e.g., integers vs. floats), which is maintained in this implementation.</li>
 *   <li><strong>Key Types:</strong> While YAML supports complex keys, this implementation
 *       works with {@link String} keys. {@link #wrap(Object)} and every operation that returns a
 *       changed map convert other keys, such as the number in {@code 1: one}.</li>
 *   <li><strong>Dates, Binary Values and Sets:</strong> SnakeYAML creates {@link Date}, {@code byte[]}
 *       and {@link Set} for them. They stay as they are in YAML data, can be read as ISO 8601 text,
 *       Base64 text and list, and become that in another format.</li>
 *   <li><strong>Insertion Order:</strong> {@link LinkedHashMap} is used to preserve the order
 *       of fields as they appear in the original YAML document.</li>
 * </ul>
 *
 * <h2>Immutability Contract</h2>
 * <p>No operation changes the data it receives:</p>
 * <ul>
 *   <li>{@link #set(Object, String, Object)} and {@link #mergeToMap(Object, Object, Object)} copy the
 *       outer level of the map and make a deep copy of the new value</li>
 *   <li>{@link #mergeToMap(Object, Object)} copies the outer level of the first map and makes deep
 *       copies of the values of the second one</li>
 *   <li>{@link #mergeToList(Object, Object)} copies the outer level of the list and makes a deep copy
 *       of the value</li>
 *   <li>{@link #remove(Object, String)} copies the outer level of the map</li>
 *   <li>The copied values count the list or map they are put into as one level: a value with
 *       {@link #MAX_DEPTH} or more levels is an error, so that the result can be copied again</li>
 *   <li>{@link #createMap(Stream)} and {@link #createList(Stream)} copy nothing: their result holds the
 *       given objects</li>
 * </ul>
 * <p>The values that were already in a map or list are therefore the same objects in the result.
 * SnakeYAML's native types ({@link ArrayList}, {@link LinkedHashMap}) can be changed, so treat both as
 * read-only, or make an independent copy with {@link #wrap(Object)} first.</p>
 *
 * <h2>Error Handling</h2>
 * <p>Operations that may fail return {@link DataResult} instead of throwing exceptions:</p>
 * <ul>
 *   <li>Type mismatches result in {@link DataResult#error(String)} with descriptive messages</li>
 *   <li>Successful operations return {@link DataResult#success(Object)}</li>
 *   <li>Callers should check {@link DataResult#isSuccess()} or use {@link DataResult#result()}</li>
 * </ul>
 * <p>Error messages name the kind of the value and not its content, which can be large or private.
 * For example: {@code "Not a string: map"} or {@code "Not a map: list"}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>This class is fully thread-safe:</p>
 * <ul>
 *   <li>The singleton instance can be safely shared across threads</li>
 *   <li>All operations are stateless and side-effect free</li>
 *   <li>No internal mutable state exists</li>
 * </ul>
 * <p>However, the data structures produced by this class ({@link ArrayList},
 * {@link LinkedHashMap}) are not thread-safe themselves. Callers must ensure proper
 * synchronization if the same data structure is accessed from multiple threads.</p>
 *
 * <h2>Performance Considerations</h2>
 * <ul>
 *   <li><strong>Copy Overhead:</strong> Every change copies the outer level of the map or list and
 *       the whole inserted value. For large data structures, consider batching modifications.</li>
 *   <li><strong>No Node Wrapper:</strong> Unlike Gson/Jackson, SnakeYAML's native types
 *       have no wrapper overhead, resulting in slightly better memory efficiency for
 *       large datasets.</li>
 *   <li><strong>Batch Modifications:</strong> Prefer {@link #createMap(Stream)} and
 *       {@link #createList(Stream)} over repeated {@link #set} or {@link #mergeToList}
 *       calls to minimize copy operations.</li>
 *   <li><strong>Stream Operations:</strong> Stream-based operations are lazy and support
 *       short-circuiting where applicable.</li>
 *   <li><strong>Instanceof Checks:</strong> Type checking uses {@code instanceof} which is
 *       highly optimized in modern JVMs and has negligible performance impact.</li>
 * </ul>
 *
 * @author Erik Pförtner
 * @see DynamicOps
 * @see de.splatgames.aether.datafixers.api.dynamic.Dynamic
 * @see DataResult
 * @since 0.4.0
 */
public final class SnakeYamlOps implements DynamicOps<Object>, SharedReads.Source<Object> {

    /**
     * The deepest nesting of lists and maps that {@link #convertTo(DynamicOps, Object)} and the copies of this class
     * follow: {@value}. A deeper value is an {@link IllegalArgumentException} and not a {@link StackOverflowError}.
     *
     * @since 1.0.0
     */
    public static final int MAX_DEPTH = Conversions.MAX_DEPTH;

    /**
     * The values that a conversion of data of this format into Gson or Jackson may always copy again for lists, maps
     * and sets that occur more than once in its input: {@value}.
     *
     * <p>SnakeYAML loads an alias as a second reference to the same collection, and a tree built in Java or a fix can
     * put one collection in several places as well. Gson and Jackson get a copy of such a collection for each place,
     * because their trees are changed in place by the programs that use them. Nested aliases multiply, so that a short
     * text can stand for far more values than it has. The conversion makes at most this number of values again, or
     * {@link #MAX_REPEAT_FACTOR} times as many as occur once in the input if that is more; otherwise it stops with an
     * {@link IllegalArgumentException} whose message names the limit. Each element of a list counts as a value, an
     * empty list or map included, and so does each entry of a map, with its key. The values are counted
     * before the conversion builds anything, so that such an input is refused before the tree grows. A default map in
     * each of many entries, such as one of 10 fields in 200,000 entries, passes.</p>
     *
     * <p>{@link #wrap(Object)}, {@link #unwrap(Object)}, the copies of this class and a conversion into this format
     * no longer count against this number: they copy each collection once and put the copy into all its places. A
     * collection that contains itself is an {@link IllegalArgumentException} in all of them.</p>
     *
     * @since 1.0.0
     */
    public static final int MAX_REPEATED_VALUES = Conversions.MAX_REPEATED_VALUES;

    /**
     * How many times as many values as occur once in its input a conversion of data of this format into Gson or
     * Jackson may copy again for lists, maps and sets that occur more than once, when that is more than
     * {@link #MAX_REPEATED_VALUES}: {@value}.
     *
     * @since 1.0.0
     */
    public static final int MAX_REPEAT_FACTOR = Conversions.MAX_REPEAT_FACTOR;

    /**
     * The most elements of one set that {@link #wrap(Object)}, {@link #unwrap(Object)} and the copies of this class
     * copy when they share their hash code and Java cannot order them: {@value}.
     *
     * <p>A copy of a set puts each element into a {@link LinkedHashSet}, which orders elements with the same hash code
     * by comparing them. Elements of two types, such as texts and whole numbers, cannot be compared, nor can elements
     * of a type without an order, such as lists; then each new element is compared with all the others, and copying
     * many of them takes the square of their number. A set with more of them is refused with an
     * {@link IllegalArgumentException}. Elements of one type with an order and the same hash code, and elements that
     * share their hash code with a few others, are copied as before. SnakeYAML builds such a set the same way when it
     * loads a {@code !!set}, before this class sees it.</p>
     *
     * <p>Package-private: the limit is documented, not part of the API.</p>
     */
    static final int MAX_MIXED_SET_ELEMENTS = 100;

    /**
     * The most characters of text that {@link #wrap(Object)}, {@link #unwrap(Object)}, the copies of this class and a
     * conversion to another format make for the keys of maps that are lists, maps or sets: {@value}.
     *
     * <p>Such a key becomes the text of its copy, as {@link java.util.AbstractMap#toString()} writes it. A key that
     * is a list of aliases has a short YAML text and a long text as key, and the text is made at every place of the
     * key. All such texts of one copy or conversion count, and so do the texts of keys of an unknown class, such as
     * an object of a custom constructor. Outside of them, all such keys of one call count together, such as the keys
     * of a map that {@link #getMapEntries(Object)} or {@link #createMap(java.util.stream.Stream)} turns into texts.
     * An input whose key texts would be longer is an {@link IllegalArgumentException}, or an error result where the
     * method returns one.</p>
     *
     * <p>Other values that occur more than once, such as aliases to a text, a number, a binary value or a date, are
     * not limited: the copy or conversion makes them once, and all their places share the result. They stay shared in
     * memory, also in Gson or Jackson data that {@code convertTo} makes from them. Only a writer for a format without
     * aliases, such as JSON, writes such a value in full at each place: a short YAML text with many aliases to a long
     * text can then become a very long file. Write such data as YAML with anchors, or limit what you write.</p>
     *
     * @since 1.0.0
     */
    public static final int MAX_KEY_TEXT = Conversions.MAX_KEY_TEXT;

    /**
     * The singleton instance of {@code SnakeYamlOps}.
     *
     * <p>This instance should be used for all SnakeYAML operations throughout the application.
     * It is immutable, stateless, and thread-safe, making it suitable for use in any context
     * including multi-threaded environments and dependency injection containers.</p>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Direct usage
     * Object yamlString = SnakeYamlOps.INSTANCE.createString("hello");
     *
     * // With Dynamic
     * Dynamic<Object> dynamic = new Dynamic<>(SnakeYamlOps.INSTANCE, yamlData);
     *
     * // With Codecs
     * DataResult<Object> result = myCodec.encodeStart(SnakeYamlOps.INSTANCE, value);
     *
     * // With SnakeYAML parser
     * Yaml yaml = new Yaml();
     * Object parsed = SnakeYamlOps.wrap(yaml.load(inputStream));
     * Dynamic<Object> wrapped = new Dynamic<>(SnakeYamlOps.INSTANCE, parsed);
     * }</pre>
     */
    public static final SnakeYamlOps INSTANCE = new SnakeYamlOps();

    /**
     * Sentinel object representing the YAML null value.
     *
     * <p>This singleton instance represents the absence of a value in YAML, corresponding to
     * YAML's explicit {@code null} or {@code ~} values. Unlike using Java's {@code null} directly,
     * this sentinel allows the {@link DynamicOps} contract to be fulfilled (which requires
     * {@link #empty()} to return a non-null value).</p>
     *
     * <p><b>Usage</b></p>
     * <pre>{@code
     * // Check if a value is the YAML null sentinel
     * if (value == SnakeYamlOps.NULL) {
     *     // Handle null case
     * }
     *
     * // Create an explicit null value
     * Object nullValue = SnakeYamlOps.NULL;
     * }</pre>
     *
     * <p><b>Serialization Note</b></p>
     * <p>When serializing data containing this sentinel to YAML text using SnakeYAML, you should
     * convert the sentinel back to Java {@code null} before serialization. Use
     * {@link #unwrap(Object)} for this purpose:</p>
     * <pre>{@code
     * Object data = ...; // May contain YamlNull.INSTANCE
     * Object unwrapped = SnakeYamlOps.unwrap(data);
     * String yaml = new Yaml().dump(unwrapped);
     * }</pre>
     *
     * @see #empty()
     * @see #isNull(Object)
     * @see #unwrap(Object)
     */
    public static final Object NULL = YamlNull.INSTANCE;

    /**
     * The length of a day in milliseconds.
     */
    private static final long MILLIS_PER_DAY = 86_400_000L;

    /**
     * The length of a second in milliseconds.
     */
    private static final long MILLIS_PER_SECOND = 1_000L;

    /**
     * Private constructor to enforce singleton pattern.
     *
     * <p>This constructor is intentionally private to prevent instantiation from outside
     * the class. Use {@link #INSTANCE} to access the singleton instance.</p>
     *
     * <p>The singleton pattern is used because this class is stateless and all operations
     * are pure functions, making multiple instances unnecessary and wasteful.</p>
     */
    private SnakeYamlOps() {
        // Singleton - use INSTANCE
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the {@link #NULL} sentinel which represents the absence of a value in YAML.
     * This corresponds to YAML's explicit {@code null} or {@code ~} values.</p>
     *
     * <p>The sentinel object is used instead of Java's {@code null} to satisfy the
     * {@link DynamicOps} contract which requires this method to return a non-null value.
     * Use {@link #isNull(Object)} to check if a value is the null sentinel, or compare
     * directly with {@code == SnakeYamlOps.NULL}.</p>
     *
     * <p>When serializing data to YAML text format, use {@link #unwrap(Object)} to convert
     * the sentinel back to Java {@code null} before passing to SnakeYAML.</p>
     *
     * @return the {@link #NULL} sentinel representing the absence of a value; never {@code null}
     * @see #NULL
     * @see #isNull(Object)
     * @see #unwrap(Object)
     */
    @NotNull
    @Override
    public Object empty() {
        return YamlNull.INSTANCE;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given value represents a map/object structure. In SnakeYAML's
     * native representation, maps are stored as {@link Map} instances (typically
     * {@link LinkedHashMap} to preserve insertion order).</p>
     *
     * @param value the value to check; must not be {@code null}
     * @return {@code true} if the value is a {@link Map} instance, {@code false} otherwise
     *         (including for {@link List}, primitives, and {@code null})
     */
    @Override
    public boolean isMap(@NotNull final Object value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value instanceof Map;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given value represents a list/array structure. In SnakeYAML's
     * native representation, lists are stored as {@link List} instances (typically
     * {@link ArrayList}).</p>
     *
     * <p>A {@link Set}, which SnakeYAML creates for {@code !!set}, counts as a list of its elements.</p>
     *
     * @param value the value to check; must not be {@code null}
     * @return {@code true} if the value is a {@link List} instance, {@code false} otherwise
     *         (including for {@link Map}, primitives, and {@code null})
     */
    @Override
    public boolean isList(@NotNull final Object value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value instanceof List || value instanceof Set;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given value represents a string. In SnakeYAML's native
     * representation, strings are stored as standard Java {@link String} instances.</p>
     *
     * <p>A {@link Date} and a {@code byte[]}, which SnakeYAML creates for a date without quotes and
     * for {@code !!binary}, count as strings, because {@link #getStringValue(Object)} can read them
     * as text.</p>
     *
     * @param value the value to check; must not be {@code null}
     * @return {@code true} if the value is a {@link String} instance, {@code false} otherwise
     *         (including for numeric and boolean values)
     */
    @Override
    public boolean isString(@NotNull final Object value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value instanceof String || value instanceof Date || value instanceof byte[];
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given value represents a numeric value. In SnakeYAML's native
     * representation, numbers are stored as their Java wrapper types ({@link Integer},
     * {@link Long}, {@link Double}, {@link Float}, {@link Byte}, {@link Short}) which all
     * implement the {@link Number} interface.</p>
     *
     * @param value the value to check; must not be {@code null}
     * @return {@code true} if the value is a {@link Number} instance, {@code false} otherwise
     *         (including for string and boolean values)
     */
    @Override
    public boolean isNumber(@NotNull final Object value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value instanceof Number;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Determines whether the given value represents a boolean value. In SnakeYAML's native
     * representation, booleans are stored as Java {@link Boolean} instances. YAML supports
     * various boolean representations ({@code true}, {@code false}, {@code yes}, {@code no},
     * {@code on}, {@code off}) which SnakeYAML normalizes to Java {@link Boolean}.</p>
     *
     * @param value the value to check; must not be {@code null}
     * @return {@code true} if the value is a {@link Boolean} instance, {@code false} otherwise
     *         (including for string and numeric values)
     */
    @Override
    public boolean isBoolean(@NotNull final Object value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value instanceof Boolean;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a string value for the SnakeYAML format. Since SnakeYAML uses native Java
     * types, the input string is returned directly without wrapping.</p>
     *
     * @param value the string value to create; must not be {@code null}
     * @return the string value itself; never {@code null}
     */
    @NotNull
    @Override
    public Object createString(@NotNull final String value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates an integer value for the SnakeYAML format. The value is auto-boxed to an
     * {@link Integer} wrapper which is the standard SnakeYAML representation for integers.</p>
     *
     * @param value the integer value to create
     * @return the integer value as an {@link Integer}; never {@code null}
     */
    @NotNull
    @Override
    public Object createInt(final int value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a long value for the SnakeYAML format. The value is auto-boxed to a
     * {@link Long} wrapper. SnakeYAML preserves the distinction between integer and long
     * types during parsing and serialization.</p>
     *
     * <p><strong>Note:</strong> When serializing to YAML text, very large long values are
     * represented as-is and may not be parseable by all YAML implementations.</p>
     *
     * @param value the long value to create
     * @return the long value as a {@link Long}; never {@code null}
     */
    @NotNull
    @Override
    public Object createLong(final long value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a float value for the SnakeYAML format. The value is auto-boxed to a
     * {@link Float} wrapper. SnakeYAML represents floating-point numbers in YAML's
     * standard notation.</p>
     *
     * <p><strong>Note:</strong> YAML supports special float values ({@code .inf}, {@code -.inf},
     * {@code .nan}) which map to {@link Float#POSITIVE_INFINITY}, {@link Float#NEGATIVE_INFINITY},
     * and {@link Float#NaN} respectively.</p>
     *
     * @param value the float value to create
     * @return the float value as a {@link Float}; never {@code null}
     */
    @NotNull
    @Override
    public Object createFloat(final float value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a double value for the SnakeYAML format. The value is auto-boxed to a
     * {@link Double} wrapper. This is the default type for floating-point numbers in
     * SnakeYAML when no specific type hint is provided.</p>
     *
     * <p><strong>Note:</strong> YAML supports special float values ({@code .inf}, {@code -.inf},
     * {@code .nan}) which map to {@link Double#POSITIVE_INFINITY}, {@link Double#NEGATIVE_INFINITY},
     * and {@link Double#NaN} respectively.</p>
     *
     * @param value the double value to create
     * @return the double value as a {@link Double}; never {@code null}
     */
    @NotNull
    @Override
    public Object createDouble(final double value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a byte value for the SnakeYAML format. The value is auto-boxed to a
     * {@link Byte} wrapper.</p>
     *
     * <p><strong>Note:</strong> YAML does not have a dedicated byte type. When serialized
     * to YAML text and re-parsed, the value may be interpreted as a regular integer.
     * The specific byte type is only preserved within the Java representation.</p>
     *
     * @param value the byte value to create
     * @return the byte value as a {@link Byte}; never {@code null}
     */
    @NotNull
    @Override
    public Object createByte(final byte value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a short value for the SnakeYAML format. The value is auto-boxed to a
     * {@link Short} wrapper.</p>
     *
     * <p><strong>Note:</strong> YAML does not have a dedicated short type. When serialized
     * to YAML text and re-parsed, the value may be interpreted as a regular integer.
     * The specific short type is only preserved within the Java representation.</p>
     *
     * @param value the short value to create
     * @return the short value as a {@link Short}; never {@code null}
     */
    @NotNull
    @Override
    public Object createShort(final short value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a boolean value for the SnakeYAML format. The value is auto-boxed to a
     * {@link Boolean} wrapper. When serialized to YAML, this produces {@code true} or
     * {@code false} literals.</p>
     *
     * @param value the boolean value to create
     * @return the boolean value as a {@link Boolean}; never {@code null}
     */
    @NotNull
    @Override
    public Object createBoolean(final boolean value) {
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a numeric value for the SnakeYAML format from any {@link Number} subclass. The
     * standard classes of Java, {@link java.math.BigInteger} and {@link java.math.BigDecimal}
     * included, are stored directly. A number of any other class, such as the one that Gson uses for
     * parsed JSON, becomes the standard class that keeps its value, because SnakeYAML writes a
     * {@code !!float} tag for a class it does not know.</p>
     *
     * @param value the number value to create; must not be {@code null}
     * @return the number value; never {@code null}
     */
    @NotNull
    @Override
    public Object createNumeric(@NotNull final Number value) {
        Preconditions.checkNotNull(value, "value must not be null");
        return Conversions.standardNumber(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the string value from a SnakeYAML native type. This operation succeeds
     * only if the input is a {@link String} instance.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link String}, {@link Date} or {@code byte[]} instance</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link String} (e.g., Map, List, Number, Boolean, null)</li>
     * </ul>
     *
     * <p><b>Dates and Binary Values</b></p>
     * <ul>
     *   <li>A {@link Date} is read as ISO 8601 text in UTC: {@code 2024-01-02} if the time is
     *       midnight, otherwise with the time, such as {@code 2024-01-02T03:04:05Z}</li>
     *   <li>A {@code byte[]} is read as Base64 text</li>
     * </ul>
     *
     * @param input the value to extract the string from; must not be {@code null}
     * @return a {@link DataResult} containing the string value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<String> getStringValue(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!isString(input)) {
            return DataResult.error("Not a string: " + kindOf(input));
        }
        return DataResult.success(textOf(input));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the numeric value from a SnakeYAML native type. This operation succeeds
     * only if the input is a {@link Number} instance (including {@link Integer}, {@link Long},
     * {@link Double}, {@link Float}, {@link Byte}, {@link Short}, and other Number subclasses).</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link Number} instance (any subclass)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link Number} (e.g., Map, List, String, Boolean, null)</li>
     * </ul>
     *
     * <p>The returned {@link Number} preserves the original numeric type, allowing callers
     * to use type-specific accessors like {@link Number#intValue()} or
     * {@link Number#doubleValue()}.</p>
     *
     * @param input the value to extract the number from; must not be {@code null}
     * @return a {@link DataResult} containing the number value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Number> getNumberValue(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!(input instanceof Number)) {
            return DataResult.error("Not a number: " + kindOf(input));
        }
        return DataResult.success((Number) input);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Extracts the boolean value from a SnakeYAML native type. This operation succeeds
     * only if the input is a {@link Boolean} instance.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link Boolean} instance</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link Boolean} (e.g., Map, List, String, Number, null)</li>
     * </ul>
     *
     * @param input the value to extract the boolean from; must not be {@code null}
     * @return a {@link DataResult} containing the boolean value on success, or an error
     *         message describing why extraction failed; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Boolean> getBooleanValue(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!(input instanceof Boolean)) {
            return DataResult.error("Not a boolean: " + kindOf(input));
        }
        return DataResult.success((Boolean) input);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty list for the SnakeYAML format. Returns a new {@link ArrayList}
     * instance, which is the standard list implementation used by SnakeYAML.</p>
     *
     * <p>The returned list is mutable but should be treated as immutable by callers to
     * maintain consistency with the immutability contract of this class.</p>
     *
     * @return a new empty {@link ArrayList}; never {@code null}
     */
    @NotNull
    @Override
    public Object emptyList() {
        return new ArrayList<>();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new list containing all elements from the provided stream. Elements are
     * added to an {@link ArrayList} in encounter order. The stream is consumed completely
     * by this operation.</p>
     *
     * <p><strong>Note:</strong> {@code null} elements in the stream are added as-is, which
     * is valid in SnakeYAML's representation (unlike some JSON libraries).</p>
     *
     * @param values a stream of values to include in the list; must not be {@code null};
     *               may be empty; may contain {@code null} elements
     * @return a new {@link ArrayList} containing all stream elements in order;
     *         never {@code null}
     */
    @NotNull
    @Override
    public Object createList(@NotNull final Stream<Object> values) {
        Preconditions.checkNotNull(values, "values must not be null");
        final List<Object> list = new ArrayList<>();
        values.forEach(list::add);
        return list;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the elements of a list as a stream. This operation succeeds only if the
     * input is a {@link List} instance.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link List} or {@link Set} instance (including empty ones)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link List} (e.g., Map, primitive, null)</li>
     * </ul>
     *
     * <p>The returned stream provides sequential access to list elements in order. The
     * stream does not support parallel processing by default.</p>
     *
     * @param input the value to extract list elements from; must not be {@code null}
     * @return a {@link DataResult} containing a stream of list elements on success,
     *         or an error message if the input is not a list; never {@code null}
     */
    @NotNull
    @Override
    @SuppressWarnings("unchecked")
    public DataResult<Stream<Object>> getList(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!isList(input)) {
            return DataResult.error("Not a list: " + kindOf(input));
        }
        return DataResult.success(((Collection<Object>) input).stream());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new list by appending a value to an existing list. This operation creates
     * a shallow copy of the input list and a deep copy of the value to preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input list is a {@link List} or {@link Set} instance</li>
     *   <li>Input list is the {@link #NULL} sentinel (treated as empty list)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input list is not a {@link List} instance (e.g., Map, primitive)</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original list is never modified. A new
     * {@link ArrayList} is created from the original elements, and the value is deep-copied
     * before being appended to ensure nested structures are also copied.</p>
     *
     * @param list  the list to append to; must not be {@code null}
     * @param value the value to append; must not be {@code null}
     * @return a {@link DataResult} containing the new list with the appended value,
     *         or an error message if the list is not valid; never {@code null}
     */
    @NotNull
    @Override
    @SuppressWarnings("unchecked")
    public DataResult<Object> mergeToList(@NotNull final Object list,
                                          @NotNull final Object value) {
        Preconditions.checkNotNull(list, "list must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!isList(list) && !isNull(list)) {
            return DataResult.error("Not a list: " + kindOf(list));
        }
        final List<Object> result = isNull(list) ? new ArrayList<>() : new ArrayList<>((Collection<Object>) list);
        try {
            result.add(copyAsChild(value));
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
        return DataResult.success(result);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new empty map for the SnakeYAML format. Returns a new {@link LinkedHashMap}
     * instance, which preserves insertion order and is the standard map implementation used
     * by SnakeYAML for YAML objects/mappings.</p>
     *
     * <p>The returned map is mutable but should be treated as immutable by callers to
     * maintain consistency with the immutability contract of this class.</p>
     *
     * @return a new empty {@link LinkedHashMap}; never {@code null}
     */
    @NotNull
    @Override
    public Object emptyMap() {
        return new LinkedHashMap<>();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new map from a stream of key-value pairs. Keys are converted to strings
     * via {@link Object#toString()}; entries with {@code null} keys are skipped.</p>
     *
     * <p><b>Key Handling</b></p>
     * <ul>
     *   <li>Keys are converted to strings via {@link Object#toString()}; a key that is a list, map or set is written
     *       in the same form without calling itself for each level, and the keys that are collections or of an
     *       unknown class may take up at most {@link #MAX_KEY_TEXT} characters together for all keys of one call;
     *       more end with an {@link IllegalArgumentException}</li>
     *   <li>Entries with {@code null} keys are silently skipped</li>
     *   <li>Duplicate keys result in the last value being retained</li>
     * </ul>
     *
     * <p><b>Value Handling</b></p>
     * <ul>
     *   <li>Values are added as-is without modification</li>
     *   <li>{@code null} values are valid and preserved</li>
     * </ul>
     *
     * <p>A {@link LinkedHashMap} is used to preserve the insertion order of entries,
     * matching SnakeYAML's behavior of maintaining field order from the source YAML.</p>
     *
     * @param entries a stream of key-value pairs; must not be {@code null}; may be empty
     * @return a new {@link LinkedHashMap} containing all valid entries; never {@code null}
     * @throws IllegalArgumentException if a key is a list, map or set that {@link #deepCopy(Object)} refuses, or if
     *                                  the keys that are lists, maps or sets or of an unknown class make more than
     *                                  {@link #MAX_KEY_TEXT} characters of text together
     */
    @NotNull
    @Override
    public Object createMap(@NotNull final Stream<Pair<Object, Object>> entries) {
        Preconditions.checkNotNull(entries, "entries must not be null");
        final Map<String, Object> map = new LinkedHashMap<>();
        final long[] keyText = new long[1]; // Characters of the keys of this call that count against MAX_KEY_TEXT
        entries.forEach(pair -> {
            final Object keyObj = pair.first();
            final Object valueObj = pair.second();
            if (keyObj == null) {
                return; // Skip entries with null keys
            }
            final String key = keyText(keyObj, Repeats.current(), keyText);
            map.put(key, valueObj == null ? YamlNull.INSTANCE : valueObj);
        });
        return map;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Returns the entries of a map as a stream of key-value pairs. This operation succeeds
     * only if the input is a {@link Map} instance.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input is a {@link Map} instance (including empty maps)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input is not a {@link Map} (e.g., List, primitive, null)</li>
     * </ul>
     *
     * <p>Each entry in the returned stream has:</p>
     * <ul>
     *   <li>Key: the key as {@link String}, converted as in {@link #wrap(Object)}</li>
     *   <li>Value: the entry's value (may be any type including {@code null})</li>
     * </ul>
     *
     * @param input the value to extract map entries from; must not be {@code null}
     * @return a {@link DataResult} containing a stream of key-value pairs on success,
     *         or an error message if the input is not a map; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Stream<Pair<Object, Object>>> getMapEntries(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        if (!(input instanceof Map)) {
            return DataResult.error("Not a map: " + kindOf(input));
        }
        final Map<String, Object> map;
        try {
            map = withStringKeys((Map<?, ?>) input);
        } catch (final IllegalArgumentException e) {
            if (Repeats.current() != null) {
                throw e; // A conversion that reads the map stops with the reason
            }
            return DataResult.error(String.valueOf(e.getMessage()));
        }
        return DataResult.success(
                map.entrySet().stream()
                        .map(entry -> Pair.of(entry.getKey(), entry.getValue()))
        );
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new map by adding or updating a key-value pair in an existing map. This
     * operation creates a shallow copy of the input map and a deep copy of the value to
     * preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Input map is a {@link Map} instance</li>
     *   <li>Input map is the {@link #NULL} sentinel (treated as empty map)</li>
     *   <li>Key is a {@link String}</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>Input map is not a {@link Map} instance (e.g., List, primitive)</li>
     *   <li>Key is not a {@link String}</li>
     *   <li>Two keys of a map become the same string, see {@link #wrap(Object)}</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original map is never modified. A new
     * {@link LinkedHashMap} is created from the original entries, and the value is
     * deep-copied before being added.</p>
     *
     * @param map   the map to add the entry to; must not be {@code null}
     * @param key   the key for the entry; must not be {@code null}; must be a {@link String}
     * @param value the value for the entry; must not be {@code null}
     * @return a {@link DataResult} containing the new map with the added entry,
     *         or an error message if parameters are invalid; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Object> mergeToMap(@NotNull final Object map,
                                         @NotNull final Object key,
                                         @NotNull final Object value) {
        Preconditions.checkNotNull(map, "map must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!(map instanceof Map) && !isNull(map)) {
            return DataResult.error("Not a map: " + kindOf(map));
        }
        if (!(key instanceof String)) {
            return DataResult.error("Key is not a string: " + kindOf(key));
        }
        try {
            final Map<String, Object> result = isNull(map) ? new LinkedHashMap<>() : copyOf((Map<?, ?>) map);
            result.put((String) key, copyAsChild(value));
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new map by merging all entries from a second map into a copy of the first
     * map. This operation creates deep copies of all values to preserve immutability.</p>
     *
     * <p><b>Success Conditions</b></p>
     * <ul>
     *   <li>Both inputs are {@link Map} instances</li>
     *   <li>Either input may be the {@link #NULL} sentinel (treated as empty map)</li>
     * </ul>
     *
     * <p><b>Failure Conditions</b></p>
     * <ul>
     *   <li>First input is not a {@link Map} instance</li>
     *   <li>Second input is not a {@link Map} instance</li>
     *   <li>Two keys of a map become the same string, see {@link #wrap(Object)}</li>
     * </ul>
     *
     * <p><b>Merge Behavior</b></p>
     * <ul>
     *   <li>Entries from the second map override entries with the same key in the first</li>
     *   <li>Entries unique to either map are included in the result</li>
     *   <li>Insertion order from the first map is preserved, with new entries appended</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> Neither input map is modified. A new
     * {@link LinkedHashMap} is created, and all values from the second map are deep-copied
     * before being added.</p>
     *
     * @param map   the base map; must not be {@code null}
     * @param other the map to merge into the base; must not be {@code null}
     * @return a {@link DataResult} containing the merged map, or an error message
     *         if either input is invalid; never {@code null}
     */
    @NotNull
    @Override
    public DataResult<Object> mergeToMap(@NotNull final Object map,
                                         @NotNull final Object other) {
        Preconditions.checkNotNull(map, "map must not be null");
        Preconditions.checkNotNull(other, "other must not be null");
        if (!(map instanceof Map) && !isNull(map)) {
            return DataResult.error("First argument is not a map: " + kindOf(map));
        }
        if (!(other instanceof Map) && !isNull(other)) {
            return DataResult.error("Second argument is not a map: " + kindOf(other));
        }
        try {
            final Map<String, Object> result = isNull(map) ? new LinkedHashMap<>() : copyOf((Map<?, ?>) map);
            if (!isNull(other)) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> copy = (Map<String, Object>) Objects.requireNonNull(deepCopy(other));
                result.putAll(copy);
            }
            return DataResult.success(result);
        } catch (final IllegalArgumentException e) {
            return DataResult.error(String.valueOf(e.getMessage()));
        }
    }

    /**
     * Counts, before a codec of this library reads the elements of a list or the fields of a map, the values that it
     * would read at all places of the input, and refuses the input beyond the limits {@link #MAX_REPEATED_VALUES} and
     * {@link #MAX_REPEAT_FACTOR}, deeper than {@link #MAX_DEPTH}, or if a list, map or set contains itself, as a
     * conversion into Gson or Jackson refuses such data. A list or map behind several aliases is read in full at each
     * place, as such a conversion copies it for each place, so the same limits apply. The count happens once for one
     * parse or read, at its outermost list or map, before anything is built; its time and memory grow with the
     * distinct values of the input.
     *
     * <p><b>Internal:</b> called by the codecs of this library; no API.</p>
     *
     * @param input the value that a codec reads; must not be {@code null}
     * @return the message for the error result if the input must not be read, or {@code null}
     */
    @Override
    @Nullable
    @ApiStatus.Internal
    public String refuseRead(@NotNull final Object input) {
        Preconditions.checkNotNull(input, "input must not be null");
        return Conversions.readRefusal(input);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Retrieves a field value from a map by key. Returns {@code null} if the input is
     * not a map or the key does not exist.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>Returns the field value if the input is a {@link Map} containing the key</li>
     *   <li>Returns {@code null} if the input is not a {@link Map}</li>
     *   <li>Returns {@code null} if the key does not exist in the map</li>
     *   <li>Returns the actual value (which may be {@code null}) if the key exists</li>
     * </ul>
     *
     * <p><strong>Note:</strong> This method does not distinguish between a missing key
     * and a key mapped to {@code null}. Use {@link #has(Object, String)} to check for
     * key existence when this distinction matters.</p>
     *
     * <p>Data that did not go through {@link #wrap(Object)} can have keys that are no strings, such as
     * the number in {@code 1: one}. This method does not find them.</p>
     *
     * @param input the value to retrieve the field from; must not be {@code null}
     * @param key   the field name to retrieve; must not be {@code null}
     * @return the field value if found, or {@code null} if not found or input is not a map
     */
    @Override
    @Nullable
    @SuppressWarnings("unchecked")
    public Object get(@NotNull final Object input,
                      @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!(input instanceof Map)) {
            return null;
        }
        final Map<String, Object> map = (Map<String, Object>) input;
        return map.get(key);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new map with a field set to the specified value. This operation creates
     * a shallow copy of the input map (if it is a map) and a deep copy of the value to
     * preserve immutability.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>If input is a {@link Map}: creates a copy and sets/updates the field</li>
     *   <li>If input is not a {@link Map}: creates a new map with just the field</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is a map, a new {@link LinkedHashMap} is created from the original entries.
     * The value is deep-copied before being added to ensure nested structures are not
     * shared between the original and the copy.</p>
     *
     * @param input    the value to set the field on; must not be {@code null}
     * @param key      the field name to set; must not be {@code null}
     * @param newValue the value to set; must not be {@code null}
     * @return a new {@link LinkedHashMap} with the field set; never {@code null}
     * @throws IllegalArgumentException if two keys of a map become the same string, see
     *                                  {@link #wrap(Object)}, if the value has {@link #MAX_DEPTH} or more levels
     *                                  of lists and maps, so that the result would be deeper than {@link #MAX_DEPTH},
     *                                  or if the keys of the map that are lists, maps or sets make more than
     *                                  {@link #MAX_KEY_TEXT} characters of text together
     */
    @NotNull
    @Override
    public Object set(@NotNull final Object input,
                      @NotNull final String key,
                      @NotNull final Object newValue) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        Preconditions.checkNotNull(newValue, "newValue must not be null");
        final Map<String, Object> result;
        if (input instanceof Map) {
            result = copyOf((Map<?, ?>) input);
        } else {
            result = new LinkedHashMap<>();
        }
        result.put(key, copyAsChild(newValue));
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Creates a new map with a field removed. This operation creates a shallow copy of
     * the input map to preserve immutability.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>If input is a {@link Map}: creates a copy and removes the field</li>
     *   <li>If input is not a {@link Map}: returns the input unchanged</li>
     *   <li>If the key does not exist: returns a copy without modification</li>
     * </ul>
     *
     * <p><strong>Immutability:</strong> The original input is never modified. When the
     * input is a map, a new {@link LinkedHashMap} is created from the original entries
     * before the field is removed.</p>
     *
     * @param input the value to remove the field from; must not be {@code null}
     * @param key   the field name to remove; must not be {@code null}
     * @return a new value with the field removed (or unchanged if not applicable);
     *         never {@code null}
     * @throws IllegalArgumentException if two keys of a map become the same string, see
     *                                  {@link #wrap(Object)}, or if the keys of the map that are lists, maps or sets
     *                                  make more than {@link #MAX_KEY_TEXT} characters of text together
     */
    @NotNull
    @Override
    public Object remove(@NotNull final Object input,
                         @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!(input instanceof Map)) {
            return input;
        }
        final Map<String, Object> result = copyOf((Map<?, ?>) input);
        result.remove(key);
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Checks whether a map contains a field with the specified key.</p>
     *
     * <p><b>Behavior</b></p>
     * <ul>
     *   <li>Returns {@code true} if input is a {@link Map} and contains the key</li>
     *   <li>Returns {@code false} if input is not a {@link Map}</li>
     *   <li>Returns {@code false} if the key does not exist</li>
     * </ul>
     *
     * <p><strong>Note:</strong> This method returns {@code true} even if the key is
     * mapped to {@code null}. It only checks for key existence, not value validity.
     * This is useful to distinguish between "key not present" and "key present with
     * null value".</p>
     *
     * @param input the value to check; must not be {@code null}
     * @param key   the field name to check for; must not be {@code null}
     * @return {@code true} if the input is a map containing the key, {@code false} otherwise
     */
    @Override
    @SuppressWarnings("unchecked")
    public boolean has(@NotNull final Object input,
                       @NotNull final String key) {
        Preconditions.checkNotNull(input, "input must not be null");
        Preconditions.checkNotNull(key, "key must not be null");
        if (!(input instanceof Map)) {
            return false;
        }
        return ((Map<String, Object>) input).containsKey(key);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Converts data from another {@link DynamicOps} format to SnakeYAML's native Java
     * types. This method recursively converts all nested structures, handling primitives,
     * lists, and maps appropriately.</p>
     *
     * <p>If the source has the same format, the result is the copy that {@link #wrap(Object)} makes:
     * every value stays as it is, dates, binary values and sets included.</p>
     *
     * <p>A value that is not null never becomes null: if it has no counterpart, the conversion
     * fails.</p>
     *
     * <p><b>Conversion Process</b></p>
     * <p>The conversion attempts to identify the input type in the following order:</p>
     * <ol>
     *   <li><strong>Boolean:</strong> If {@link DynamicOps#getBooleanValue} succeeds,
     *       returns a {@link Boolean}</li>
     *   <li><strong>Number:</strong> If {@link DynamicOps#getNumberValue} succeeds,
     *       creates the number via {@link #createNumeric(Number)}</li>
     *   <li><strong>String:</strong> If {@link DynamicOps#getStringValue} succeeds,
     *       returns the {@link String}</li>
     *   <li><strong>List:</strong> If {@link DynamicOps#getList} succeeds,
     *       creates an {@link ArrayList} with recursively converted elements</li>
     *   <li><strong>Map:</strong> If {@link DynamicOps#getMapEntries} succeeds,
     *       creates a {@link LinkedHashMap} with recursively converted entries</li>
     *   <li><strong>Null:</strong> The null of the source format becomes the {@link #NULL} sentinel</li>
     *   <li><strong>Anything else:</strong> Throws an {@link IllegalArgumentException} that names
     *       the class of the value</li>
     * </ol>
     *
     * <p><b>Edge Cases</b></p>
     * <ul>
     *   <li>Map entries with {@code null} keys are skipped</li>
     *   <li>Map entries with {@code null} values are converted to the {@link #NULL} sentinel</li>
     *   <li>Empty collections are preserved as empty ArrayList/LinkedHashMap</li>
     * </ul>
     *
     * <p><b>Format-Specific Notes</b></p>
     * <ul>
     *   <li>Gson's {@code JsonNull} is converted to the {@link #NULL} sentinel</li>
     *   <li>Jackson's {@code NullNode} is converted to the {@link #NULL} sentinel</li>
     *   <li>Numeric types are preserved where the source format supports them</li>
     * </ul>
     *
     * <p><b>Limits</b></p>
     * <p>The conversion follows at most {@link #MAX_DEPTH} levels of lists and maps, without recursion, so it needs no
     * deep stack. A list or map that occurs more than once in the input, which is no tree of Gson or Jackson, is
     * converted once, and the result takes all its places. A list or map that contains itself is refused. A long text,
     * number or
     * binary value that occurs more than once is converted once, and all its places share the result. The texts of
     * keys that are lists, maps or sets may have at most {@link #MAX_KEY_TEXT} characters in all.</p>
     *
     * @param sourceOps the {@link DynamicOps} instance for the source format; must not be
     *                  {@code null}
     * @param input     the value to convert from the source format; must not be {@code null}
     * @param <U>       the type parameter of the source format
     * @return the converted value as a SnakeYAML native type; returns the {@link #NULL}
     *         sentinel for the null of the source format; never {@code null}
     * @throws IllegalArgumentException if the input or a value in it has no counterpart in this format, or if lists and
     *                                  maps in it are nested deeper than {@link #MAX_DEPTH}, or if a limit for the
     *                                  texts of keys is reached, or
     *                                  if two keys of a map become the same string
     */
    @NotNull
    @Override
    public <U> Object convertTo(@NotNull final DynamicOps<U> sourceOps,
                                @NotNull final U input) {
        Preconditions.checkNotNull(sourceOps, "sourceOps must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        if (sourceOps instanceof SnakeYamlOps) {
            return wrap(input); // Same format: keep every value as it is
        }
        return Conversions.convert(sourceOps, input, this);
    }

    /**
     * Creates a deep copy of the given value.
     *
     * <p>This method recursively copies all nested {@link Map} and {@link List} instances
     * to ensure complete isolation between the original data structure and the copy. This
     * is essential for maintaining the immutability contract because SnakeYAML uses mutable
     * Java collections.</p>
     *
     * <p><b>Copy Behavior by Type</b></p>
     * <ul>
     *   <li><strong>null:</strong> Returns {@code null}</li>
     *   <li><strong>YamlNull sentinel:</strong> Returns the sentinel as-is (it's a singleton)</li>
     *   <li><strong>Map:</strong> Creates a new {@link LinkedHashMap} with recursively
     *       deep-copied values and with string keys, see {@link #wrap(Object)}</li>
     *   <li><strong>List:</strong> Creates a new {@link ArrayList} with recursively
     *       deep-copied elements</li>
     *   <li><strong>Set:</strong> Creates a new {@link LinkedHashSet} with recursively
     *       deep-copied elements</li>
     *   <li><strong>Date and byte[]:</strong> Returns a copy, because both can be changed</li>
     *   <li><strong>Primitives:</strong> Returns the value as-is (String, Number, Boolean
     *       are immutable in Java)</li>
     *   <li><strong>A list, map or set in several places:</strong> Copied once; the copy takes all its places</li>
     * </ul>
     *
     * <p><b>Performance Note:</b> Unlike Jackson-based implementations which delegate to
     * the optimized {@code JsonNode.deepCopy()}, this method performs a manual recursive
     * copy using Java reflection-free iteration. For very large data structures, this may
     * be measurably slower. Consider using Jackson-based implementations
     * ({@link de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps}) for
     * performance-sensitive use cases.</p>
     *
     * <p><b>Performance Note</b></p>
     * <p>Deep copying has O(n) time and space complexity where n is the number of distinct
     * elements in the structure. For large data structures, this can be significant.
     * Consider using batch operations ({@link #createMap(Stream)}, {@link #createList(Stream)})
     * to minimize the number of copy operations.</p>
     *
     * @param value the value to copy; may be {@code null} or the {@link #NULL} sentinel
     * @return a deep copy of the value, or the value itself if it is immutable;
     *         {@code null} if the input is {@code null}
     * @throws IllegalArgumentException if two keys of a map become the same string, if lists and maps are nested
     *                                  deeper than {@link #MAX_DEPTH}, if a collection contains itself, or if the
     *                                  texts of keys that are collections would be longer than {@link #MAX_KEY_TEXT}
     */
    @Nullable
    private static Object deepCopy(@Nullable final Object value) {
        return new Copier(UnaryOperator.identity()).copy(value, 0);
    }

    /**
     * Copies a value that becomes an element of a list or the value of a map, with the limits of
     * {@link #deepCopy(Object)}. The copy counts the new list or map around it as one level, so that the result is
     * at most {@link #MAX_DEPTH} levels deep, as deep as {@link #convertTo(DynamicOps, Object)} copies.
     *
     * @param value the value to copy; may be {@code null}
     * @return the copy
     * @throws IllegalArgumentException if the result would be deeper than {@link #MAX_DEPTH}, or if
     *                                  {@link #deepCopy(Object)} refuses the value for another reason
     */
    @Nullable
    private static Object copyAsChild(@Nullable final Object value) {
        return new Copier(UnaryOperator.identity()).copy(value, 1);
    }

    /**
     * Copies a map, turns its keys into strings and applies a function to its values.
     *
     * <p>A key that is a list, map or set passes through the function as well before it becomes text, so that a
     * {@link Copier} applies its limits to keys as to values.</p>
     *
     * @param map      the map to copy
     * @param function the function for the values, and for keys that are lists, maps or sets
     * @return a new map in the same order
     * @throws IllegalArgumentException if two keys become the same string, if a key is a collection that
     *                                  {@link #keyText(Object)} refuses, or if the keys of the map make more than
     *                                  {@link #MAX_KEY_TEXT} characters of text together
     */
    @NotNull
    private static Map<String, Object> convertKeys(@NotNull final Map<?, ?> map,
                                                   @NotNull final UnaryOperator<Object> function) {
        final Map<String, Object> copy = Maps.newLinkedHashMapWithExpectedSize(map.size());
        final Repeats repeats = Repeats.current();
        final long[] keyText = new long[1]; // Characters of the keys of this call that count against MAX_KEY_TEXT
        for (final Map.Entry<?, ?> entry : map.entrySet()) {
            final Object rawKey = entry.getKey();
            final String key = keyText(isCollection(rawKey) ? function.apply(rawKey) : rawKey, repeats, keyText);
            final int size = copy.size();
            copy.put(key, function.apply(entry.getValue()));
            if (copy.size() == size) { // The result of put does not tell it if the first value was null
                throw sameKeys(copy, key);
            }
        }
        return copy;
    }

    /**
     * Creates the exception for two keys of a map that become the same string, such as {@code 1} and {@code "1"}.
     *
     * <p>The message names the positions of the two entries and the length of the key, not the key: keys come from
     * the data, and a message can reach a log.</p>
     *
     * @param copy the map with string keys, after the second key was put
     * @param key  the string of both keys
     * @return the exception, never {@code null}
     */
    @NotNull
    private static IllegalArgumentException sameKeys(@NotNull final Map<String, ?> copy, @NotNull final String key) {
        int first = 1;
        for (final String other : copy.keySet()) {
            if (other.equals(key)) {
                break;
            }
            first++;
        }
        return new IllegalArgumentException("Two keys of a YAML map become the same string, a text of "
                + key.length() + " characters: the keys of entries " + first + " and " + (copy.size() + 1));
    }

    /**
     * Copies a map with its keys as strings. The values are not copied.
     *
     * @param map the map to copy
     * @return a new map in the same order
     * @throws IllegalArgumentException if two keys become the same string
     */
    @NotNull
    private static Map<String, Object> copyOf(@NotNull final Map<?, ?> map) {
        return convertKeys(map, UnaryOperator.identity());
    }

    /**
     * Returns a map with string keys: the given one if it has no other keys, otherwise a copy.
     *
     * @param map the map
     * @return a map with the same entries and string keys
     * @throws IllegalArgumentException if two keys become the same string
     */
    @NotNull
    @SuppressWarnings("unchecked")
    private static Map<String, Object> withStringKeys(@NotNull final Map<?, ?> map) {
        for (final Object key : map.keySet()) {
            if (!(key instanceof String)) {
                return copyOf(map);
            }
        }
        return (Map<String, Object>) map;
    }

    /**
     * Returns the string for the key of a map.
     *
     * <p>A key that is a list, map or set is copied with the limits of {@link #deepCopy(Object)} before its text is
     * made. Its text then has as many values as the copy, and a key that contains itself is refused instead of
     * printed without end.</p>
     *
     * <p>Inside a walk, such as a conversion that reads this map, the text of a key that is a collection or of an
     * unknown class counts against {@link #MAX_KEY_TEXT}, and the text of a long key that occurs again, such as an
     * alias to a long number, is made once and shared.</p>
     *
     * @param key     the key; may be {@code null}
     * @param repeats the walk that runs on this thread, or {@code null}
     * @return {@code "null"} for {@code null}, the text of {@link #getStringValue(Object)} for a date
     *         or binary value, otherwise {@link Object#toString()}
     * @throws IllegalArgumentException if the key is a collection that {@link #deepCopy(Object)} refuses, or if a
     *                                  limit is reached
     */
    @NotNull
    private static String keyText(@Nullable final Object key, @Nullable final Repeats repeats) {
        if (repeats == null) {
            return keyText(key);
        }
        if (isCollection(key)) {
            return collectionText(Objects.requireNonNull(deepCopy(key)), repeats, 0);
        }
        return Copier.leafKeyText(key, repeats);
    }

    /**
     * Returns the string for the key of a map, inside a walk or in one call outside of one.
     *
     * <p>Outside of a walk, the keys of one call share {@link #MAX_KEY_TEXT}: the text of a key that is a
     * collection or of an unknown class counts in {@code spent}, so that the keys of one map cannot make more text
     * together than one key may make.</p>
     *
     * @param key     the key; may be {@code null}
     * @param repeats the walk that runs on this thread, or {@code null}
     * @param spent   the characters that the earlier keys of this call counted outside of a walk, one element that
     *                this method raises
     * @return the text, see {@link #keyText(Object, Repeats)}
     * @throws IllegalArgumentException if the key is a collection that {@link #deepCopy(Object)} refuses, or if a
     *                                  limit is reached
     */
    @NotNull
    private static String keyText(@Nullable final Object key, @Nullable final Repeats repeats,
                                  final long @NotNull [] spent) {
        if (repeats != null) {
            return keyText(key, repeats);
        }
        final String text;
        if (isCollection(key)) {
            text = collectionText(Objects.requireNonNull(deepCopy(key)), null, MAX_KEY_TEXT - spent[0]);
        } else if (key != null && Repeats.textLength(key) < 0) {
            text = textOf(key);
        } else {
            return keyText(key);
        }
        spent[0] += text.length();
        if (spent[0] > MAX_KEY_TEXT) {
            throw Conversions.keyTextTooLong();
        }
        return text;
    }

    /**
     * Returns the string for the key of a map, outside of a walk.
     *
     * @param key the key; may be {@code null}
     * @return the text, see {@link #keyText(Object, Repeats)}
     * @throws IllegalArgumentException if the key is a collection that {@link #deepCopy(Object)} refuses, or whose
     *                                  text is longer than {@link #MAX_KEY_TEXT}
     */
    @NotNull
    private static String keyText(@Nullable final Object key) {
        if (key == null) {
            return "null";
        }
        return isCollection(key) ? collectionText(Objects.requireNonNull(deepCopy(key)), null, MAX_KEY_TEXT)
                : textOf(key);
    }

    /**
     * Returns whether a value is a map, list or set, the values that a {@link Copier} counts. An array of objects,
     * which SnakeYAML makes of the pairs of {@code !!pairs}, counts as a list.
     *
     * @param value the value; may be {@code null}
     * @return {@code true} for a {@link Map}, {@link List}, {@link Set} or {@code Object[]}
     */
    private static boolean isCollection(@Nullable final Object value) {
        return value instanceof Map<?, ?> || value instanceof List<?> || value instanceof Set<?>
                || value instanceof Object[];
    }

    /**
     * Returns the text of a value.
     *
     * @param value the value
     * @return ISO 8601 text in UTC for a {@link Date}, Base64 text for a {@code byte[]}, otherwise
     *         {@link Object#toString()}
     */
    @NotNull
    private static String textOf(@NotNull final Object value) {
        if (value instanceof Date date) {
            return dateText(date);
        }
        if (value instanceof byte[] bytes) {
            return Base64.getEncoder().encodeToString(bytes);
        }
        return value.toString();
    }

    /**
     * Returns a date as ISO 8601 text in UTC.
     *
     * <p>{@link SimpleDateFormat} uses the same calendar as SnakeYAML, so that a date before 1582 keeps
     * its day.</p>
     *
     * @param date the date
     * @return the day if the time is midnight, otherwise day and time, with milliseconds if there are any
     */
    @NotNull
    private static String dateText(@NotNull final Date date) {
        final long time = Math.floorMod(date.getTime(), MILLIS_PER_DAY);
        final String pattern;
        if (time == 0) {
            pattern = "yyyy-MM-dd";
        } else if (time % MILLIS_PER_SECOND == 0) {
            pattern = "yyyy-MM-dd'T'HH:mm:ss'Z'";
        } else {
            pattern = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";
        }
        final SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(date);
    }

    /**
     * Names the kind of a value for an error message.
     *
     * <p>Messages name the kind and not the content: text for a large map or list would cost time and memory in
     * proportion to its size for every failed check, and the content can be private.</p>
     *
     * @param value the value
     * @return {@code "null"}, {@code "map"}, {@code "list"}, {@code "set"}, {@code "string"}, {@code "number"},
     *         {@code "boolean"}, {@code "date"}, {@code "binary"}, or the name of the class of any other value
     */
    @NotNull
    private static String kindOf(@NotNull final Object value) {
        if (isNull(value)) {
            return "null";
        }
        if (value instanceof Map<?, ?>) {
            return "map";
        }
        if (value instanceof List<?>) {
            return "list";
        }
        if (value instanceof Set<?>) {
            return "set";
        }
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof Number) {
            return "number";
        }
        if (value instanceof Boolean) {
            return "boolean";
        }
        if (value instanceof Date) {
            return "date";
        }
        return value instanceof byte[] ? "binary" : value.getClass().getName();
    }

    /**
     * Returns a string representation of this {@code DynamicOps} instance.
     *
     * <p>This method returns a fixed string identifying the implementation, useful for
     * debugging, logging, and error messages. The returned value uniquely identifies this
     * implementation among other {@link DynamicOps} implementations in the Aether Datafixers
     * ecosystem.</p>
     *
     * @return the string {@code "SnakeYamlOps"}; never {@code null}
     */
    @Override
    @NotNull
    public String toString() {
        return "SnakeYamlOps";
    }

    /**
     * Checks whether the given value is the YAML null sentinel.
     *
     * <p>This method provides a convenient way to check if a value represents YAML's null
     * without directly comparing to {@link #NULL}.</p>
     *
     * @param value the value to check; may be {@code null}
     * @return {@code true} if the value is the YAML null sentinel, {@code false} otherwise
     */
    public static boolean isNull(@Nullable final Object value) {
        return value == YamlNull.INSTANCE;
    }

    /**
     * Recursively converts the YAML null sentinel back to Java {@code null}.
     *
     * <p>This method should be used before serializing data to YAML text format using
     * SnakeYAML, as SnakeYAML expects Java {@code null} for null values, not the sentinel.</p>
     *
     * <p><b>Conversion Behavior</b></p>
     * <ul>
     *   <li>{@link #NULL} sentinel is converted to Java {@code null}</li>
     *   <li>{@link Map} instances are recursively copied, and their keys become strings: {@code null}
     *       becomes {@code "null"}, a date or binary value the text of {@link #getStringValue(Object)},
     *       and every other key the text of {@link Object#toString()}</li>
     *   <li>{@link List} and {@link Set} instances are recursively copied</li>
     *   <li>A list, map or set that occurs in several places, such as through a YAML alias or a default map that a
     *       fix put into many entries, is copied for each place, so that {@code Yaml.dump} writes it in full at each
     *       place without anchors and aliases. This holds while the copies make at most {@link #MAX_REPEATED_VALUES}
     *       values again, or {@link #MAX_REPEAT_FACTOR} times the values that occur once, counted before anything is
     *       copied. Beyond that, as with nested aliases, it is copied once and the copy takes all its places, so
     *       that {@code Yaml.dump} writes it once with an anchor and then aliases.</li>
     *   <li>All other values keep their type and content</li>
     * </ul>
     *
     * <p><b>Example</b></p>
     * <pre>{@code
     * // Data structure with sentinel values
     * Map<String, Object> data = new LinkedHashMap<>();
     * data.put("name", "Alice");
     * data.put("nickname", SnakeYamlOps.NULL);
     *
     * // Convert for serialization
     * Object unwrapped = SnakeYamlOps.unwrap(data);
     *
     * // Now safe to serialize with SnakeYAML
     * String yaml = new Yaml().dump(unwrapped);
     * // Output: {name: Alice, nickname: null}
     * }</pre>
     *
     * @param value the value to unwrap; may be {@code null}
     * @return the value with all sentinel instances replaced by Java {@code null}
     * @throws IllegalArgumentException if two keys of a map become the same string, such as {@code 1}
     *                                  and {@code "1"}, in which case the message names the key; if lists, maps and
     *                                  sets are nested deeper than {@link #MAX_DEPTH}; if one of them contains
     *                                  itself, such as the list of {@code a: &a [*a]}; if the texts of keys that
     *                                  are collections would be longer than {@link #MAX_KEY_TEXT}; or if a set has
     *                                  more than 100 elements with the same hash code that Java cannot order,
     *                                  being of different types or of a type without an order
     */
    @Nullable
    public static Object unwrap(@Nullable final Object value) {
        // The plain objects go to Yaml.dump: each place gets its own copy, unless that would make far more values
        return new Copier(child -> isNull(child) ? null : child, Conversions.repeatsWithinLimits(value))
                .copy(value, 0);
    }

    /**
     * Recursively converts Java {@code null} values to the YAML null sentinel.
     *
     * <p>This method should be used after parsing YAML with SnakeYAML to ensure all null
     * values are represented by the sentinel, making the data safe to use with
     * {@link DynamicOps} methods that require non-null values.</p>
     *
     * <p><b>Conversion Behavior</b></p>
     * <ul>
     *   <li>Java {@code null} is converted to {@link #NULL} sentinel</li>
     *   <li>{@link Map} instances are recursively copied, and their keys become strings: {@code null}
     *       becomes {@code "null"}, a date or binary value the text of {@link #getStringValue(Object)},
     *       and every other key the text of {@link Object#toString()}</li>
     *   <li>{@link List} and {@link Set} instances are recursively copied</li>
     *   <li>A list, map or set that occurs in several places is copied once, and the copy takes all its places</li>
     *   <li>All other values keep their type and content</li>
     * </ul>
     *
     * <p><b>Example</b></p>
     * <pre>{@code
     * // Parse YAML with SnakeYAML
     * Yaml yaml = new Yaml();
     * Object parsed = yaml.load("name: Alice\nnickname: null");
     *
     * // Wrap null values for use with DynamicOps
     * Object wrapped = SnakeYamlOps.wrap(parsed);
     *
     * // Now safe to use with Dynamic
     * Dynamic<Object> dynamic = new Dynamic<>(SnakeYamlOps.INSTANCE, wrapped);
     * }</pre>
     *
     * @param value the value to wrap; may be {@code null}
     * @return the value with all Java {@code null} instances replaced by the sentinel;
     *         never {@code null} (returns {@link #NULL} if input is {@code null})
     * @throws IllegalArgumentException if two keys of a map become the same string, such as {@code 1}
     *                                  and {@code "1"}, in which case the message names the key; if lists, maps and
     *                                  sets are nested deeper than {@link #MAX_DEPTH}; if one of them contains
     *                                  itself, such as the list of {@code a: &a [*a]}; if the texts of keys that
     *                                  are collections would be longer than {@link #MAX_KEY_TEXT}; or if a set has
     *                                  more than 100 elements with the same hash code that Java cannot order,
     *                                  being of different types or of a type without an order
     */
    @NotNull
    public static Object wrap(@Nullable final Object value) {
        final Object wrapped = new Copier(child -> child != null ? child : YamlNull.INSTANCE).copy(value, 0);
        return wrapped != null ? wrapped : YamlNull.INSTANCE;
    }

    /**
     * Copies a tree of Java collections once, as {@link #wrap(Object)}, {@link #unwrap(Object)} and
     * {@link #deepCopy(Object)} need it.
     *
     * <p>The copy keeps the collections that are being copied on a stack of its own instead of the Java stack, so
     * that it needs the same small part of the Java stack for every depth. Maps become maps with string keys, lists
     * and sets are copied in their order, and every other value passes through the function for null. Keys of maps
     * that are collections are copied like values before they become text. Each collection of the input is copied
     * once: {@link Repeats} remembers its copy by identity, never by {@code equals} or {@code hashCode}, and a further
     * place of the collection takes the same copy, so that time and memory grow with the distinct collections. The
     * copy stops with an {@link IllegalArgumentException}:</p>
     * <ul>
     *   <li>below {@link #MAX_DEPTH} levels of collections, also where a copy that is taken again would reach
     *       deeper</li>
     *   <li>at a collection that contains itself, when the copy reaches it again inside itself</li>
     *   <li>when the texts of keys that are collections or of an unknown class would have more than
     *       {@link #MAX_KEY_TEXT} characters</li>
     * </ul>
     *
     * <p>A binary value of at least {@link Conversions#MIN_SHARED_TEXT} characters of Base64 that occurs more than
     * once, such as through an alias, is copied once, and the copy takes each of its places, as the value did in the
     * input. A shorter binary value and a date are copied at each place. Texts,
     * numbers and the other values of SnakeYAML are not changed by anyone and are not copied, so all their places
     * share them and they are not counted. The text of a long key that occurs again is made once. The text of a key
     * that is a collection counts in full against {@link #MAX_KEY_TEXT}. An object of another class, such as one of
     * a custom constructor, is passed on unchanged and not counted: the conversions refuse it, and only its own
     * representer writes it. An array of objects, as {@code !!pairs} makes them, is copied into a list.</p>
     */
    private static final class Copier {

        /**
         * Stands for a collection that was opened and whose copy is not finished.
         */
        private static final Object OPENED = new Object();

        /**
         * The function that the copy of every value that is no collection passes through.
         */
        private final UnaryOperator<Object> nulls;

        /**
         * Whether a list or map that occurs in several places gets a copy for each place.
         */
        private final boolean eachPlace;

        /**
         * Creates a copier.
         *
         * @param nulls the function for every value that is no collection, such as one that replaces {@code null}
         */
        Copier(@NotNull final UnaryOperator<Object> nulls) {
            this(nulls, false);
        }

        /**
         * Creates a copier that copies a list or map once for all its places, or once for each place.
         *
         * @param nulls     the function for every value that is no collection, such as one that replaces
         *                  {@code null}
         * @param eachPlace whether a list or map that occurs in several places gets a copy for each place; only after
         *                  {@link Conversions#repeatsWithinLimits(Object)} said yes for the value
         */
        Copier(@NotNull final UnaryOperator<Object> nulls, final boolean eachPlace) {
            this.nulls = nulls;
            this.eachPlace = eachPlace;
        }

        /**
         * Copies a value that lies below a known number of collections.
         *
         * @param value the value; may be {@code null}
         * @param depth the number of collections around the value
         * @return the copy
         * @throws IllegalArgumentException if two keys of a map become the same string, or if a limit is reached
         */
        @Nullable
        Object copy(@Nullable final Object value, final int depth) {
            if (value == null || !isCollection(value)) {
                return leaf(value, null);
            }
            return this.eachPlace ? Repeats.runEachPlace(repeats -> walk(value, depth, repeats))
                    : Repeats.run(repeats -> walk(value, depth, repeats));
        }

        /**
         * Copies a collection in one walk with the given limits.
         */
        @Nullable
        private Object walk(@NotNull final Object value, final int depth, @NotNull final Repeats repeats) {
            final Deque<Level> open = new ArrayDeque<>();
            start(value, depth, repeats, open);
            Object done = OPENED;
            int doneLevels = 0;
            while (true) {
                final Level level = Objects.requireNonNull(open.peek());
                if (done != OPENED) {
                    level.levels = Math.max(level.levels, doneLevels);
                    level.accept(level.phase == Level.KEY ? collectionText(Objects.requireNonNull(done), repeats, 0)
                            : done);
                    done = OPENED;
                    doneLevels = 0;
                }
                final Object next;
                if (level.phase == Level.VALUE_NEXT) {
                    level.phase = Level.VALUE;
                    next = level.value;
                } else if (level.phase == Level.NO_ENTRY && level.children.hasNext()) {
                    final Object child = level.children.next();
                    if (level.map != null) {
                        final Map.Entry<?, ?> entry = (Map.Entry<?, ?>) child;
                        level.value = entry.getValue();
                        final Object rawKey = entry.getKey();
                        if (!isCollection(rawKey)) {
                            level.key = leafKeyText(rawKey, repeats);
                            level.phase = Level.VALUE_NEXT;
                            continue;
                        }
                        level.phase = Level.KEY;
                        next = rawKey;
                    } else {
                        next = child;
                    }
                } else {
                    open.pop();
                    repeats.leave();
                    final Object copy = level.copy();
                    repeats.finish(level.made, copy, level.levels + 1, 0);
                    if (open.isEmpty()) {
                        return copy;
                    }
                    done = copy;
                    doneLevels = level.levels + 1;
                    continue;
                }
                if (next != null && isCollection(next)) {
                    if (repeats.earlier(next, depth + open.size()) instanceof Repeats.Made made) {
                        done = made.result(); // A further place of a collection takes its one copy
                        doneLevels = made.levels();
                    } else {
                        start(next, depth + open.size(), repeats, open);
                    }
                } else {
                    done = leaf(next, repeats);
                }
            }
        }

        /**
         * Opens a collection on top of the stack.
         */
        private static void start(@NotNull final Object collection,
                                  final int depth,
                                  @NotNull final Repeats repeats,
                                  @NotNull final Deque<Level> open) {
            repeats.checkDepth(depth);
            open.push(new Level(collection, repeats.enter(collection)));
        }

        /**
         * Copies a value that is no collection and passes it through the function for null.
         *
         * @param value   the value; may be {@code null}
         * @param repeats the limits of the walk, or {@code null} for a value outside of any collection
         */
        @Nullable
        private Object leaf(@Nullable final Object value, @Nullable final Repeats repeats) {
            if (!(value instanceof byte[]) && !(value instanceof Date)) {
                return this.nulls.apply(value);
            }
            final Repeats sharing = repeats != null && Repeats.textLength(value) >= Conversions.MIN_SHARED_TEXT
                    ? repeats : null;
            final Object earlier = sharing != null ? sharing.earlier(value, 0) : null;
            if (earlier != null) {
                return earlier;
            }
            final Object copy = value instanceof byte[] bytes ? bytes.clone() : ((Date) value).clone();
            if (sharing != null) {
                sharing.remember(value, copy);
            }
            return copy;
        }

        /**
         * Returns the text of a key that is no collection. The text of a key with a long text, such as a long number
         * or a binary value, is made once and shared by its later places; the text of a key of an unknown class
         * counts against {@link #MAX_KEY_TEXT} at every place.
         */
        @NotNull
        private static String leafKeyText(@Nullable final Object key, @NotNull final Repeats repeats) {
            final int length = Repeats.textLength(key);
            if (key == null || (length >= 0 && length < Conversions.MIN_SHARED_TEXT)) {
                return keyText(key);
            }
            if (length < 0) {
                final String text = keyText(key);
                repeats.countText(text.length());
                return text;
            }
            final String earlier = repeats.earlierKey(key);
            if (earlier != null) {
                return earlier;
            }
            final String text = textOf(key);
            repeats.rememberKey(key, text);
            return text;
        }

        /**
         * A collection whose children are being copied.
         */
        private static final class Level {

            /** No entry of a map is being copied. */
            static final int NO_ENTRY = 0;

            /** The key of the current entry is a collection that is being copied. */
            static final int KEY = 1;

            /** The key of the current entry is done, its value is next. */
            static final int VALUE_NEXT = 2;

            /** The value of the current entry is being copied. */
            static final int VALUE = 3;

            /** The record of its copy, see {@link Repeats#enter(Object)}. */
            @Nullable
            final Repeats.Made made;

            /** The most levels of collections of a copied child. */
            int levels;

            /** The children that are left: entries of a map, or elements. */
            @NotNull
            final Iterator<?> children;

            /** The copy of a map, or {@code null}. */
            @Nullable
            final Map<String, Object> map;

            /** The copy of a list or set, or {@code null}. */
            @Nullable
            final Collection<Object> elements;

            /** The state of the current entry of a map. */
            int phase = NO_ENTRY;

            /** The text of the key of the current entry. */
            @Nullable
            String key;

            /** The value of the current entry. */
            @Nullable
            Object value;

            Level(@NotNull final Object source, @Nullable final Repeats.Made made) {
                this.made = made;
                if (source instanceof Map<?, ?> input) {
                    this.map = Maps.newLinkedHashMapWithExpectedSize(input.size());
                    this.elements = null;
                    this.children = input.entrySet().iterator();
                } else if (source instanceof List<?> input) {
                    this.map = null;
                    this.elements = new ArrayList<>(input.size());
                    this.children = input.iterator();
                } else if (source instanceof Object[] input) {
                    this.map = null;
                    this.elements = new ArrayList<>(input.length);
                    this.children = Arrays.asList(input).iterator();
                } else {
                    checkMixedElements((Set<?>) source);
                    this.map = null;
                    this.elements = new LinkedHashSet<>();
                    this.children = ((Set<?>) source).iterator();
                }
            }

            /**
             * Takes the copy of a child, or the text of a key that is a collection.
             *
             * @throws IllegalArgumentException if two keys of a map become the same string
             */
            void accept(@Nullable final Object copy) {
                if (this.map == null) {
                    Objects.requireNonNull(this.elements).add(copy);
                } else if (this.phase == KEY) {
                    this.key = (String) copy;
                    this.phase = VALUE_NEXT;
                } else {
                    final String name = Objects.requireNonNull(this.key);
                    final int size = this.map.size();
                    this.map.put(name, copy);
                    if (this.map.size() == size) { // The result of put does not tell it if the first value was null
                        throw sameKeys(this.map, name);
                    }
                    this.phase = NO_ENTRY;
                    this.key = null;
                    this.value = null;
                }
            }

            /**
             * Returns the finished copy.
             */
            @NotNull
            Object copy() {
                return this.map != null ? this.map : Objects.requireNonNull(this.elements);
            }
        }
    }

    /**
     * Refuses a set with more than {@link #MAX_MIXED_SET_ELEMENTS} elements that share one hash code while they are
     * not all of one type, or of a type without an order, before it is copied.
     *
     * @param set the set to copy
     * @throws IllegalArgumentException if the set has more such elements
     */
    private static void checkMixedElements(@NotNull final Set<?> set) {
        if (set.size() <= MAX_MIXED_SET_ELEMENTS) {
            return;
        }
        // For each hash code: the type of its first element, the number of its elements, and whether Java cannot
        // order them
        final Map<Integer, Object[]> byHash = new HashMap<>();
        for (final Object element : set) {
            final Class<?> type = element == null ? Void.class : element.getClass();
            final Object[] group = byHash.computeIfAbsent(Objects.hashCode(element),
                    hash -> new Object[] {type, 0, false});
            group[1] = (int) group[1] + 1;
            if (group[0] != type || element != null && !(element instanceof Comparable<?>)) {
                group[2] = true;
            }
            if ((boolean) group[2] && (int) group[1] > MAX_MIXED_SET_ELEMENTS) {
                throw new IllegalArgumentException("A set has more than " + MAX_MIXED_SET_ELEMENTS
                        + " elements with the same hash code that Java cannot keep apart quickly");
            }
        }
    }

    /**
     * Returns the text of a copied collection in the form of {@link java.util.AbstractMap#toString()} and
     * {@link java.util.AbstractCollection#toString()}, without recursion.
     *
     * <p>The characters of the text count against {@link #MAX_KEY_TEXT}, within the walk that made the copy or,
     * without one, within the budget that the other keys of the same call left: a key that is a list of aliases has
     * a short YAML text and a long text as key. The text stops as soon as it is over the limit.</p>
     *
     * @param copy    a collection made by a {@link Copier}, which has string keys and contains no collection twice
     *                on one path
     * @param repeats the limits of the walk that made the copy, or {@code null}
     * @param budget  the characters that the text may have without a walk; not used with a walk
     * @return the text
     * @throws IllegalArgumentException if the text is longer than the limit
     */
    @NotNull
    private static String collectionText(@NotNull final Object copy, @Nullable final Repeats repeats,
                                         final long budget) {
        final long limit = repeats != null ? repeats.remainingText() : Math.max(0, budget);
        final StringBuilder out = new StringBuilder();
        final Deque<Iterator<?>> open = new ArrayDeque<>();
        final Deque<Character> closers = new ArrayDeque<>();
        final Deque<Boolean> first = new ArrayDeque<>();
        Object next = copy;
        while (true) {
            if (next instanceof Map<?, ?> map) {
                out.append('{');
                open.push(map.entrySet().iterator());
                closers.push('}');
                first.push(Boolean.TRUE);
            } else if (next instanceof Collection<?> collection) {
                out.append('[');
                open.push(collection.iterator());
                closers.push(']');
                first.push(Boolean.TRUE);
            } else {
                // A date or binary value as the text it has as a key of its own, not as its class and identity
                out.append(textOf(next));
            }
            next = null;
            while (next == null && !open.isEmpty()) {
                final Iterator<?> iterator = open.peek();
                if (!iterator.hasNext()) {
                    open.pop();
                    first.pop();
                    out.append(closers.pop());
                    continue;
                }
                if (!first.pop()) {
                    out.append(", ");
                }
                first.push(Boolean.FALSE);
                final Object child = iterator.next();
                if (child instanceof Map.Entry<?, ?> entry) {
                    out.append(entry.getKey() == null ? "null" : textOf(entry.getKey())).append('=');
                    next = entry.getValue();
                } else {
                    next = child;
                }
                if (next == null) {
                    out.append("null");
                }
            }
            if (out.length() > limit || next == null) {
                if (repeats != null) {
                    repeats.countText(out.length());
                } else if (out.length() > limit) {
                    throw Conversions.keyTextTooLong();
                }
                if (next == null) {
                    return out.toString();
                }
            }
        }
    }

    /**
     * Sentinel class representing the YAML null value.
     *
     * <p>This is a singleton class used to represent YAML's null value in a way that
     * satisfies the {@link DynamicOps} contract (which requires non-null return values).
     * The single instance is accessible via {@link SnakeYamlOps#NULL}.</p>
     *
     * <p>This class is intentionally package-private and should not be instantiated
     * or subclassed outside of {@link SnakeYamlOps}.</p>
     */
    static final class YamlNull {
        /**
         * The singleton instance of the YAML null sentinel.
         */
        static final YamlNull INSTANCE = new YamlNull();

        /**
         * Private constructor to enforce singleton pattern.
         */
        private YamlNull() {
            // Singleton
        }

        /**
         * Returns a string representation of this null sentinel.
         *
         * @return the string {@code "null"}
         */
        @NotNull
        @Override
        public String toString() {
            return "null";
        }
    }
}
