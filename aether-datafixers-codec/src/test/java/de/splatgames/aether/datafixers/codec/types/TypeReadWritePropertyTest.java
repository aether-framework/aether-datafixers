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

package de.splatgames.aether.datafixers.codec.types;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading and writing data of generated schemas with the types built from DSL templates.
 *
 * <p>A type reads every data that fits its template, and writing what it read gives the same data again: every
 * declared field, every field a remainder holds, every variant of a tagged choice and every level of a recursive
 * type. Data that does not fit is an error, never an exception.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Generated schemas: read and write")
class TypeReadWritePropertyTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.codec.types.Gen#seeds";
    private static final int CASES = 150;
    private static final int DEPTH = 4;
    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final ObjectMapper JACKSON = new ObjectMapper();

    @NotNull
    @SuppressWarnings("unchecked")
    private static Type<Object> type(@NotNull final TypeShapes.Schema schema) {
        return (Type<Object>) schema.template().apply(TypeFamily.empty());
    }

    @NotNull
    private static <T> T roundTrip(@NotNull final Type<Object> type, @NotNull final DynamicOps<T> ops,
                                   @NotNull final T data) {
        final DataResult<Object> read = type.read(new Dynamic<>(ops, data));
        assertThat(read.error()).as("reading %s", data).isEmpty();
        final DataResult<Dynamic<T>> written = type.write(read.result().orElseThrow(), ops);
        assertThat(written.error()).as("writing what was read from %s", data).isEmpty();
        return written.result().orElseThrow().value();
    }

    /**
     * Returns the JSON text of a tree with the keys of every object sorted: field order is not part of the data, and
     * numbers compare by their text, the way they are stored.
     */
    @NotNull
    static String canonical(@NotNull final JsonElement element) {
        return GSON.toJson(sorted(element));
    }

    /**
     * Replaces every decimal by the double it denotes. Gson and Jackson print a double with different digits on
     * JDK 17, whose {@link Double#toString(double)} does not always give the shortest text; both texts denote the
     * same value. Whole numbers stay as they are, so that a long is not rounded.
     */
    @NotNull
    private static JsonElement byValue(@NotNull final JsonElement element) {
        if (element.isJsonObject()) {
            final JsonObject copy = new JsonObject();
            element.getAsJsonObject().entrySet().forEach(e -> copy.add(e.getKey(), byValue(e.getValue())));
            return copy;
        }
        if (element.isJsonArray()) {
            final JsonArray copy = new JsonArray();
            element.getAsJsonArray().forEach(e -> copy.add(byValue(e)));
            return copy;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            final String text = element.getAsString();
            if (text.indexOf('.') >= 0 || text.indexOf('e') >= 0 || text.indexOf('E') >= 0) {
                return new JsonPrimitive(Double.parseDouble(text));
            }
        }
        return element;
    }

    @NotNull
    private static JsonElement sorted(@NotNull final JsonElement element) {
        if (element.isJsonObject()) {
            final JsonObject sorted = new JsonObject();
            element.getAsJsonObject().keySet().stream().sorted()
                    .forEach(key -> sorted.add(key, sorted(element.getAsJsonObject().get(key))));
            return sorted;
        }
        if (element.isJsonArray()) {
            final JsonArray array = new JsonArray();
            element.getAsJsonArray().forEach(e -> array.add(sorted(e)));
            return array;
        }
        return element;
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("data in a Gson tree is read and written back unchanged")
    void gson(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final JsonElement data = schema.data().apply(gen);
            assertThat(canonical(roundTrip(type(schema), GsonOps.INSTANCE, data))).as("%s", schema)
                    .isEqualTo(canonical(data));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("data parsed from text with Gson is read and written back to the same JSON")
    void gsonText(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final JsonElement data = schema.data().apply(gen);
            final JsonElement parsed = JsonParser.parseString(GSON.toJson(data));
            assertThat(canonical(roundTrip(type(schema), GsonOps.INSTANCE, parsed))).as("%s", schema)
                    .isEqualTo(canonical(data));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("data parsed from text with Jackson is read and written back to the same JSON")
    void jackson(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final JsonElement data = schema.data().apply(gen);
            final JsonNode parsed = JACKSON.readTree(GSON.toJson(data));
            final JsonNode written = roundTrip(type(schema), JacksonJsonOps.INSTANCE, parsed);
            assertThat(canonical(byValue(JsonParser.parseString(JACKSON.writeValueAsString(written)))))
                    .as("%s", schema).isEqualTo(canonical(byValue(data)));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("reading twice gives equal values, and readTyped holds the same value and type")
    void readingIsDeterministic(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final Type<Object> type = type(schema);
            final Dynamic<JsonElement> data = new Dynamic<>(GsonOps.INSTANCE, schema.data().apply(gen));
            final Object first = type.read(data).result().orElseThrow();
            final Typed<Object> typed = type.readTyped(data).result().orElseThrow();
            assertThat(type.read(data).result()).contains(first);
            assertThat(typed.type()).isSameAs(type);
            assertThat(GSON.toJson(type.write(typed.value(), GsonOps.INSTANCE).result().orElseThrow().value()))
                    .isEqualTo(GSON.toJson(type.write(first, GsonOps.INSTANCE).result().orElseThrow().value()));
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("foreign data is a success or an error, never an exception, and what is read can be written again")
    void foreignData(final long seed) {
        Gen.forAll(seed, CASES * 2, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final Type<Object> type = type(schema);
            final JsonElement foreign = gen.nextBoolean()
                    ? TypeShapes.json(gen, 3)
                    : TypeShapes.any(gen, DEPTH).data().apply(gen);

            final DataResult<Object> read = type.read(new Dynamic<>(GsonOps.INSTANCE, foreign));

            assertThat(read.isSuccess() || read.error().isPresent()).isTrue();
            read.result().ifPresent(value -> assertThat(type.write(value, GsonOps.INSTANCE).error())
                    .as("%s read %s", schema, foreign).isEmpty());
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("an optional of a generated schema reads null as empty and every other value as the schema does")
    void optionalReadsWhatItsElementReads(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final Type<Object> element = type(schema);
            final Type<Optional<Object>> optional = Type.optional(element);
            final JsonElement data = gen.chance(0.3)
                    ? TypeShapes.json(gen, 3)
                    : (gen.nextBoolean() ? schema : TypeShapes.any(gen, DEPTH)).data().apply(gen);
            final Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, data);

            final DataResult<Optional<Object>> read = optional.read(dynamic);

            final DataResult<Object> inner = element.read(dynamic);
            if (data.isJsonNull()) {
                assertThat(read.result()).as("%s reading null", schema).contains(Optional.empty());
            } else if (read.result().filter(Optional::isEmpty).isPresent()) {
                // Only a part of an object reads an object without any of its fields as empty
                assertThat(data.isJsonObject()).as("%s read %s as empty", schema, data).isTrue();
            } else {
                assertThat(read.isSuccess()).as("%s reading %s", schema, data).isEqualTo(inner.isSuccess());
                assertThat(read.result()).as("%s reading %s", schema, data)
                        .isEqualTo(inner.result().map(Optional::of));
            }
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource(SEEDS)
    @DisplayName("an optional field part is empty only while its field is missing, and fails where the field fails")
    void optionalFieldPartFailsWhereTheFieldFails(final long seed) {
        Gen.forAll(seed, CASES, (gen, i) -> {
            final TypeShapes.Schema schema = TypeShapes.any(gen, DEPTH);
            final Type<Object> field = type(new TypeShapes.Schema(DSL.field("b", schema.template()), schema.data(),
                    TypeShapes.Kind.OBJECT, "b: " + schema));
            final Type<Pair<Integer, Optional<Object>>> part = Type.product(Type.field("a", Type.INT),
                    Type.optional(field));
            final JsonObject object = new JsonObject();
            object.addProperty("a", 1);
            if (gen.chance(0.8)) {
                object.add("b", gen.chance(0.3)
                        ? TypeShapes.json(gen, 3)
                        : (gen.nextBoolean() ? schema : TypeShapes.any(gen, DEPTH)).data().apply(gen));
            }
            final Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, object);

            final DataResult<Pair<Integer, Optional<Object>>> read = part.read(dynamic);

            if (object.has("b")) {
                final DataResult<Object> inner = field.read(dynamic);
                assertThat(read.isSuccess()).as("%s reading %s", schema, object).isEqualTo(inner.isSuccess());
                assertThat(read.result().map(Pair::second)).as("%s reading %s", schema, object)
                        .isEqualTo(inner.result().map(Optional::of));
            } else {
                assertThat(read.result()).as("%s reading %s", schema, object)
                        .contains(Pair.of(1, Optional.empty()));
            }
        });
    }
}
