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

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Reading with {@link Codecs#optional(Codec)} and {@link Type#optional(Type)}: only a missing value or {@code null}
 * is empty, a value that is there and does not fit is an error.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Reading an optional value")
class OptionalReadTest {

    private static final String FORMATS = "de.splatgames.aether.datafixers.codec.types.Formats#all";

    @NotNull
    private static Type<?> type(@NotNull final TypeTemplate template) {
        return template.apply(TypeFamily.empty());
    }

    @NotNull
    @SuppressWarnings("unchecked")
    private static DataResult<Object> read(@NotNull final Type<?> type, @NotNull final Dynamic<?> data) {
        return ((Type<Object>) type).read(data);
    }

    @NotNull
    private static <A, T> DataResult<A> parse(@NotNull final Codec<A> codec, @NotNull final Dynamic<T> data) {
        return codec.parse(data.ops(), data.value());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("Codecs.optional reads null as empty, a fitting value as present and a wrong value as an error")
    void codecReadsWrongValueAsError(@NotNull final String format,
                                     @NotNull final Function<String, Dynamic<?>> json) {
        final Codec<Optional<Integer>> codec = Codecs.optional(Codecs.INT);

        assertAll(
                () -> assertThat(parse(codec, json.apply("null")).result())
                        .contains(Optional.empty()),
                () -> assertThat(parse(codec, json.apply("5")).result())
                        .contains(Optional.of(5)),
                () -> assertThat(parse(codec, json.apply("\"x\"")).error()).isPresent(),
                () -> assertThat(parse(codec, json.apply("[1]")).error()).isPresent(),
                () -> assertThat(parse(codec, json.apply("{\"a\":1}")).error()).isPresent());
    }

    @Test
    @DisplayName("Codecs.optional passes the message of the inner codec on")
    void codecKeepsInnerMessage() {
        final Codec<Optional<Integer>> optional = Codecs.optional(Codecs.INT);
        final Dynamic<?> text = Formats.gson("\"x\"");

        assertThat(parse(optional, text).error()).isEqualTo(parse(Codecs.INT, text).error());
    }

    @Test
    @DisplayName("Codecs.optional keeps the partial result of the inner codec")
    void codecKeepsPartialResult() {
        final Codec<Optional<List<Integer>>> codec = Codecs.optional(Codecs.list(Codecs.INT));

        final DataResult<Optional<List<Integer>>> result = parse(codec, Formats.gson("[1,\"x\",3]"));

        assertAll(
                () -> assertThat(result.isError()).isTrue(),
                () -> assertThat(result.partialResult()).contains(Optional.of(List.of(1, 3))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("Type.optional reads null as empty, a fitting value as present and a wrong value as an error")
    void typeReadsWrongValueAsError(@NotNull final String format,
                                    @NotNull final Function<String, Dynamic<?>> json) {
        final Type<Optional<Integer>> type = Type.optional(Type.INT);

        assertAll(
                () -> assertThat(type.read(json.apply("null")).result()).contains(Optional.empty()),
                () -> assertThat(type.read(json.apply("5")).result()).contains(Optional.of(5)),
                () -> assertThat(type.read(json.apply("\"x\"")).error()).isPresent(),
                () -> assertThat(type.read(json.apply("true")).error()).isPresent());
    }

    @Test
    @DisplayName("a wrong value in a list of optionals is an error, not a hole")
    void wrongValueInListIsError() {
        final Type<?> type = type(DSL.list(DSL.optional(DSL.intType())));

        assertAll(
                () -> assertThat(read(type, Formats.gson("[1,null,3]")).result())
                        .contains(List.of(Optional.of(1), Optional.empty(), Optional.of(3))),
                () -> assertThat(read(type, Formats.gson("[1,\"x\",3]")).error()).isPresent());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("an optional part of an object is empty only while its field is missing")
    void optionalPartIsEmptyOnlyWhileMissing(@NotNull final String format,
                                             @NotNull final Function<String, Dynamic<?>> json) {
        final Type<?> type = type(DSL.and(DSL.field("a", DSL.intType()),
                DSL.optional(DSL.field("b", DSL.intType()))));

        assertAll(
                () -> assertThat(read(type, json.apply("{\"a\":1}")).result())
                        .contains(Pair.of(1, Optional.empty())),
                () -> assertThat(read(type, json.apply("{\"a\":1,\"b\":2}")).result())
                        .contains(Pair.of(1, Optional.of(2))),
                () -> assertThat(read(type, json.apply("{\"a\":1,\"b\":\"x\"}")).error()).isPresent(),
                () -> assertThat(read(type, json.apply("{\"a\":1,\"b\":null}")).error()).isPresent());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("an optional group of fields is empty while none of them is there, and an error while some miss")
    void optionalGroupOfFields(@NotNull final String format, @NotNull final Function<String, Dynamic<?>> json) {
        final Type<?> address = type(DSL.optional(DSL.and(DSL.field("street", DSL.string()),
                DSL.field("city", DSL.string()))));

        assertAll(
                () -> assertThat(read(address, json.apply("null")).result()).contains(Optional.empty()),
                () -> assertThat(read(address, json.apply("{}")).result()).contains(Optional.empty()),
                () -> assertThat(read(address, json.apply("{\"other\":1}")).result()).contains(Optional.empty()),
                () -> assertThat(read(address, json.apply("{\"street\":\"s\",\"city\":\"c\"}")).result())
                        .contains(Optional.of(Pair.of("s", "c"))),
                () -> assertThat(read(address, json.apply("{\"street\":\"s\"}")).error())
                        .hasValueSatisfying(message -> assertThat(message).contains("city")),
                () -> assertThat(read(address, json.apply("\"s\"")).error()).isPresent(),
                () -> assertThat(read(address, json.apply("7")).error()).isPresent());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("an optional tagged choice is empty while its tag is missing")
    void optionalTaggedChoice(@NotNull final String format, @NotNull final Function<String, Dynamic<?>> json) {
        final Type<?> type = Type.optional(Type.taggedChoice("kind", Map.of("dot", Type.PASSTHROUGH)));

        assertAll(
                () -> assertThat(read(type, json.apply("{\"x\":1}")).result()).contains(Optional.empty()),
                () -> assertThat(read(type, json.apply("{\"kind\":\"dot\",\"x\":1}")).result()).isPresent(),
                () -> assertThat(read(type, json.apply("{\"kind\":\"line\"}")).error()).isPresent());
    }

    @Test
    @DisplayName("a wrong value is not lost after reading and writing once: reading fails instead")
    void wrongValueIsNotLostByRoundTrip() {
        final Type<?> type = type(DSL.and(DSL.field("name", DSL.string()),
                DSL.optional(DSL.field("level", DSL.intType())), DSL.optionalField("tag", DSL.optional(DSL.intType()))));

        assertAll(
                () -> assertThat(read(type, Formats.gson("{\"name\":\"n\",\"level\":\"high\"}")).error()).isPresent(),
                () -> assertThat(read(type, Formats.gson("{\"name\":\"n\",\"tag\":\"t\"}")).error()).isPresent(),
                () -> assertThat(read(type, Formats.gson("{\"name\":\"n\",\"tag\":null}")).result())
                        .contains(Pair.of("n", Pair.of(Optional.empty(), Optional.of(Optional.empty())))));
    }

    @Test
    @DisplayName("an optional remainder reads null as empty and every other value as present")
    void optionalPassthrough() {
        final Type<Optional<Dynamic<?>>> type = Type.optional(Type.PASSTHROUGH);

        assertAll(
                () -> assertThat(type.read(Formats.gson("null")).result()).contains(Optional.empty()),
                () -> assertThat(type.read(Formats.gson("{}")).result().flatMap(o -> o).map(d -> (Object) d.value()))
                        .contains(Formats.gson("{}").value()),
                () -> assertThat(type.read(Formats.gson("\"x\"")).result().flatMap(o -> o)).isPresent());
    }
}
