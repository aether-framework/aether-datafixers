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
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Reading and writing products of fields")
class ProductTypeRoundTripTest {

    private static final String FORMATS = "de.splatgames.aether.datafixers.codec.types.Formats#all";

    @SuppressWarnings("unchecked")
    private static <T> void assertRoundTrip(final Type<?> type, final Dynamic<T> data) {
        final Object value = type.read(data).result().orElseThrow();
        final DataResult<Dynamic<T>> written = ((Type<Object>) type).write(value, data.ops());
        assertThat(written.result().map(Dynamic::value)).contains(data.value());
    }

    private static Type<?> type(final TypeTemplate template) {
        return template.apply(TypeFamily.empty());
    }

    private static <A> String write(final Type<A> type, final A value) {
        return type.write(value, GsonOps.INSTANCE).map(d -> d.value().toString()).result().orElseThrow();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("two, three and nested fields come back complete")
    void fieldsComeBackComplete(final String format, final Function<String, Dynamic<?>> json) {
        assertRoundTrip(Type.product(Type.field("a", Type.INT), Type.field("b", Type.INT)),
                json.apply("{\"a\":1,\"b\":2}"));
        assertRoundTrip(type(DSL.and(DSL.field("a", DSL.intType()), DSL.field("b", DSL.string()),
                DSL.optionalField("c", DSL.bool()))), json.apply("{\"a\":1,\"b\":\"x\",\"c\":true}"));
        assertRoundTrip(type(DSL.and(DSL.field("name", DSL.string()), DSL.field("position",
                DSL.and(DSL.field("x", DSL.intType()), DSL.field("y", DSL.intType()))))),
                json.apply("{\"name\":\"n\",\"position\":{\"x\":1,\"y\":2}}"));
        assertRoundTrip(type(DSL.and(DSL.and(DSL.field("a", DSL.intType()), DSL.field("b", DSL.intType())),
                DSL.field("c", DSL.intType()))), json.apply("{\"a\":1,\"b\":2,\"c\":3}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("a remainder keeps undeclared fields wherever it stands")
    void remainderKeepsUndeclaredFields(final String format, final Function<String, Dynamic<?>> json) {
        final Dynamic<?> data = json.apply("{\"a\":1,\"x\":[1,2],\"b\":2,\"y\":null}");
        assertRoundTrip(type(DSL.and(DSL.field("a", DSL.intType()), DSL.field("b", DSL.intType()),
                DSL.remainder())), data);
        assertRoundTrip(type(DSL.and(DSL.remainder(), DSL.field("a", DSL.intType()),
                DSL.optionalField("b", DSL.intType()))), data);
        assertRoundTrip(type(DSL.and(DSL.field("a", DSL.intType()), DSL.remainder(),
                DSL.field("b", DSL.intType()))), data);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("an optional part that is absent writes nothing and drops nothing")
    void absentOptionalPart(final String format, final Function<String, Dynamic<?>> json) {
        assertRoundTrip(type(DSL.and(DSL.field("a", DSL.intType()),
                DSL.optional(DSL.field("b", DSL.intType())))), json.apply("{\"a\":1}"));
        assertRoundTrip(type(DSL.and(DSL.optional(DSL.field("b", DSL.intType())),
                DSL.field("a", DSL.intType()))), json.apply("{\"a\":1}"));
    }

    @Test
    @DisplayName("a changed declared field wins over its old copy in the remainder")
    void changedFieldWinsOverRemainder() {
        final Dynamic<?> data = Formats.gson("{\"a\":1,\"b\":2,\"extra\":3}");

        final Type<Pair<Integer, Dynamic<?>>> last = Type.product(Type.field("a", Type.INT), Type.PASSTHROUGH);
        assertThat(write(last, Pair.of(9, data))).isEqualTo("{\"a\":9,\"b\":2,\"extra\":3}");

        final Type<Pair<Dynamic<?>, Integer>> first = Type.product(Type.PASSTHROUGH, Type.field("a", Type.INT));
        assertThat(write(first, Pair.of(data, 9))).isEqualTo("{\"a\":9,\"b\":2,\"extra\":3}");

        final Codec<Pair<Integer, Dynamic<?>>> pair =
                Codecs.pair(Codecs.INT.fieldOf("a").codec(), Type.PASSTHROUGH.codec());
        assertThat(pair.encodeStart(GsonOps.INSTANCE, Pair.of(9, data)).result().orElseThrow())
                .hasToString("{\"a\":9,\"b\":2,\"extra\":3}");
    }

    @Test
    @DisplayName("an optional field that was emptied does not come back from the remainder")
    void emptiedOptionalFieldStaysAway() {
        final Dynamic<?> data = Formats.gson("{\"a\":1,\"b\":2,\"extra\":3}");
        final Type<Pair<Optional<Integer>, Pair<Integer, Dynamic<?>>>> type = Type.product(
                Type.optionalField("a", Type.INT), Type.product(Type.field("b", Type.INT), Type.PASSTHROUGH));

        assertThat(write(type, Pair.of(Optional.empty(), Pair.of(2, data)))).isEqualTo("{\"b\":2,\"extra\":3}");
    }

    @Test
    @DisplayName("an emptied or changed field stays so with a named or an optional remainder")
    void emptiedFieldWithWrappedRemainder() {
        final Dynamic<?> data = Formats.gson("{\"a\":1,\"b\":2,\"extra\":3}");
        final Type<Optional<Integer>> a = Type.optionalField("a", Type.INT);
        final Type<Dynamic<?>> named = Type.named("outer", Type.named("rest", Type.PASSTHROUGH));
        final Type<Optional<Dynamic<?>>> optional = Type.optional(Type.PASSTHROUGH);
        final String without = "{\"b\":2,\"extra\":3}";

        assertThat(write(Type.product(a, named), Pair.of(Optional.empty(), data))).isEqualTo(without);
        assertThat(write(Type.product(named, a), Pair.of(data, Optional.empty()))).isEqualTo(without);
        assertThat(write(Type.product(named, Type.field("a", Type.INT)), Pair.of(data, 9)))
                .isEqualTo("{\"a\":9,\"b\":2,\"extra\":3}");
        assertThat(write(Type.product(a, optional), Pair.of(Optional.empty(), Optional.of(data)))).isEqualTo(without);
        assertThat(write(Type.product(a, Type.named("rest", optional)), Pair.of(Optional.empty(), Optional.of(data))))
                .isEqualTo(without);
        assertThat(write(Type.product(a, optional), Pair.of(Optional.of(5), Optional.empty()))).isEqualTo("{\"a\":5}");

        final Type<Pair<Integer, Dynamic<?>>> inner = Type.product(Type.field("b", Type.INT), Type.PASSTHROUGH);
        assertThat(write(Type.product(a, Type.named("inner", inner)), Pair.of(Optional.empty(), Pair.of(2, data))))
                .isEqualTo(without);
        assertThat(write(Type.product(a, Type.optional(inner)),
                Pair.of(Optional.empty(), Optional.of(Pair.of(2, data))))).isEqualTo(without);
        assertRoundTrip(Type.product(a, Type.optional(inner)), data);
        assertRoundTrip(Type.product(Type.optional(inner), a), data);
    }

    @Test
    @DisplayName("a tagged choice can stand next to fields and a remainder")
    void taggedChoiceInsideProduct() {
        final TypeTemplate choice = DSL.taggedChoice("type", Map.of("npc", DSL.remainder()));
        final Dynamic<?> data = Formats.gson("{\"id\":1,\"type\":\"npc\",\"x\":2}");

        assertRoundTrip(type(DSL.and(DSL.field("id", DSL.intType()), choice)), data);
        assertRoundTrip(type(DSL.and(choice, DSL.field("id", DSL.intType()))), data);
        assertRoundTrip(type(DSL.and(choice, DSL.field("id", DSL.intType()), DSL.remainder())), data);
    }

    @Test
    @DisplayName("a field is never written into a value that is not an object")
    void prefixThatIsNoObject() {
        final Codec<Integer> field = Codecs.INT.fieldOf("a").codec();

        assertThat(field.encode(1, GsonOps.INSTANCE, GsonOps.INSTANCE.createString("text")).error().orElseThrow())
                .contains("not an object").contains("text");
        assertThat(field.encode(1, GsonOps.INSTANCE, Formats.gson("{\"b\":2}").convert(GsonOps.INSTANCE).value())
                .result().orElseThrow()).hasToString("{\"b\":2,\"a\":1}");
        assertThat(Type.product(Type.PASSTHROUGH, Type.field("a", Type.INT))
                .write(Pair.of(Formats.gson("[1]"), 1), GsonOps.INSTANCE).isError()).isTrue();
        assertThat(Type.product(Type.field("a", Type.INT), Type.PASSTHROUGH)
                .write(Pair.of(1, Formats.gson("[1]")), GsonOps.INSTANCE).isError()).isTrue();
    }

    @Test
    @DisplayName("a record codec writes its fields in order")
    void recordCodecOutput() {
        record Point(int x, int y, Optional<String> name) {
        }
        final Codec<Point> codec = RecordCodecBuilder.create(i -> i.group(
                Codecs.INT.fieldOf("x").forGetter(Point::x),
                Codecs.INT.optionalFieldOf("y", 0).forGetter(Point::y),
                Codecs.STRING.optionalFieldOf("name").forGetter(Point::name)
        ).apply(i, Point::new));

        assertThat(codec.encodeStart(GsonOps.INSTANCE, new Point(1, 2, Optional.of("n"))).result().orElseThrow())
                .hasToString("{\"x\":1,\"y\":2,\"name\":\"n\"}");
        assertThat(codec.encodeStart(GsonOps.INSTANCE, new Point(1, 0, Optional.empty())).result().orElseThrow())
                .hasToString("{\"x\":1}");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("an object whose optional parts are all absent is written as an empty object, not as null")
    void allPartsAbsentGivesEmptyObject(final String format, final Function<String, Dynamic<?>> json) {
        final Type<?> settings = type(DSL.and(DSL.optional(DSL.field("a", DSL.intType())),
                DSL.optional(DSL.field("b", DSL.string()))));
        assertRoundTrip(settings, json.apply("{}"));
        assertRoundTrip(type(DSL.list(DSL.and(DSL.optional(DSL.field("a", DSL.intType())),
                DSL.optional(DSL.field("b", DSL.string()))))), json.apply("[{},{\"a\":1}]"));
        assertRoundTrip(type(DSL.and(DSL.field("inner", DSL.and(DSL.optional(DSL.field("a", DSL.intType())),
                DSL.optional(DSL.field("b", DSL.string())))), DSL.field("c", DSL.intType()))),
                json.apply("{\"inner\":{},\"c\":1}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("an object whose parts may all be absent does not read a text, a number, a list or null")
    void allPartsOptionalRejectsNonObjects(final String format, final Function<String, Dynamic<?>> json) {
        final Type<?> settings = type(DSL.and(DSL.optional(DSL.field("a", DSL.intType())), DSL.remainder()));
        for (final String data : List.of("\"text\"", "7", "[1]", "true", "null")) {
            assertThat(settings.read(json.apply(data)).error()).as(data).hasValueSatisfying(
                    message -> assertThat(message).startsWith("Expected an object, but found: "));
        }
        final Type<?> sum = type(DSL.or(DSL.and(DSL.optional(DSL.field("a", DSL.intType())),
                DSL.optional(DSL.field("b", DSL.intType()))), DSL.string()));
        assertRoundTrip(sum, json.apply("\"text\""));
    }
}
