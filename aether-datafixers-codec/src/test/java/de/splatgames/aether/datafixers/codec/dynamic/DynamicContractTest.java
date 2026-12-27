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

package de.splatgames.aether.datafixers.codec.dynamic;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.Mutator;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Checks every row of the tables on the page of dynamic operations, for each of the six adapters.
 *
 * <p>The three cases of the first table are a missing field, a field with null, and data that is no object. TOML has
 * no field with null, so that column is skipped for it.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Dynamic as documented, for each adapter")
class DynamicContractTest {

    @NotNull
    private static Dynamic<Object> settings(@NotNull final Format format) {
        final Map<String, Object> model = new LinkedHashMap<>();
        model.put("theme", "dark");
        model.put("nothing", Trees.NULL);
        model.put("a.b", 1);
        model.put("a", new LinkedHashMap<>(Map.of("b", 2)));
        model.put("last", true);
        return new Dynamic<>(format.ops(), Trees.build(format.ops(), model));
    }

    @NotNull
    private static Dynamic<Object> text(@NotNull final Format format) {
        return new Dynamic<>(format.ops(), format.ops().createString("plain"));
    }

    @NotNull
    private static Object model(@NotNull final Dynamic<Object> dynamic) {
        return Trees.read(dynamic.ops(), dynamic.value());
    }

    @NotNull
    private static List<String> keys(@NotNull final Dynamic<Object> dynamic) {
        return dynamic.asMapStream().result().orElseThrow()
                .map(pair -> Objects.requireNonNull(pair.first()).asString().result().orElseThrow())
                .collect(Collectors.toList());
    }

    /** Returns a field that the test knows to be there. */
    @NotNull
    private static Dynamic<Object> field(@NotNull final Dynamic<Object> dynamic, @NotNull final String key) {
        return Objects.requireNonNull(dynamic.get(key), key);
    }

    @Nested
    @DisplayName("reading and changing a field")
    class Fields {

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("get: Java null for a missing field and for data that is no object, a Dynamic for null")
        void get(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(data.get("missing")).isNull(),
                    () -> assertThat(text(format).get("theme")).isNull(),
                    () -> assertThat(data.get("theme")).isNotNull()
                            .extracting(Dynamic::asString).extracting(DataResult::result)
                            .isEqualTo(java.util.Optional.of("dark")));
            if (format.hasNull()) {
                assertThat(field(data, "nothing").value()).isEqualTo(format.ops().empty());
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("getOptional: empty for a missing field and no object, present for null")
        void getOptional(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(data.getOptional("missing")).isEmpty(),
                    () -> assertThat(text(format).getOptional("theme")).isEmpty(),
                    () -> assertThat(data.getOptional("theme")).isPresent());
            if (format.hasNull()) {
                assertThat(data.getOptional("nothing")).isPresent();
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("getOrEmpty: an empty object for a missing field and no object, the null value for null")
        void getOrEmpty(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(model(data.getOrEmpty("missing"))).isEqualTo(Map.of()),
                    () -> assertThat(data.getOrEmpty("missing").isMap()).isTrue(),
                    () -> assertThat(model(text(format).getOrEmpty("theme"))).isEqualTo(Map.of()));
            if (format.hasNull()) {
                assertThat(data.getOrEmpty("nothing").value()).isEqualTo(format.ops().empty());
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("has: false for a missing field and no object, true for null")
        void has(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(data.has("missing")).isFalse(),
                    () -> assertThat(text(format).has("theme")).isFalse(),
                    () -> assertThat(data.has("theme")).isTrue(),
                    () -> assertThat(data.has("nothing")).isEqualTo(format.hasNull()));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("update: no change and no call for a missing field and no object, a call for null")
        void update(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            final AtomicInteger calls = new AtomicInteger();
            final Function<Dynamic<Object>, Dynamic<Object>> counting = value -> {
                calls.incrementAndGet();
                return value.createString("new");
            };
            assertThat(data.update("missing", counting)).isSameAs(data);
            assertThat(text(format).update("theme", counting).value()).isEqualTo(text(format).value());
            assertThat(calls).hasValue(0);
            final Dynamic<Object> updated = data.update("theme", counting);
            assertThat(calls).hasValue(1);
            assertThat(keys(updated)).isEqualTo(keys(data));
            assertThat(field(updated, "theme").asString().result()).contains("new");
            if (format.hasNull()) {
                assertThat(field(data.update("nothing", counting), "nothing").asString().result()).contains("new");
                assertThat(calls).hasValue(2);
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("remove: no change for a missing field and no object, the field is gone for null")
        void remove(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(model(data.remove("missing"))).isEqualTo(model(data)),
                    () -> assertThat(model(text(format).remove("theme"))).isEqualTo("plain"),
                    () -> assertThat(data.remove("theme").has("theme")).isFalse(),
                    () -> assertThat(data.remove("nothing").has("nothing")).isFalse(),
                    () -> assertThat(data.has("theme")).as("the original is unchanged").isTrue());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("set: added at the end, replaced in place, or a new object with only the field")
        void set(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            final List<String> before = keys(data);
            final List<String> withNew = new ArrayList<>(before);
            withNew.add("added");
            assertAll(
                    () -> assertThat(keys(data.set("added", data.createInt(1)))).isEqualTo(withNew),
                    () -> assertThat(keys(data.set("theme", data.createInt(1)))).isEqualTo(before),
                    () -> assertThat(field(data.set("theme", data.createInt(1)), "theme").asInt().result())
                            .contains(1),
                    () -> assertThat(model(text(format).set("theme", data.createInt(1))))
                            .isEqualTo(Map.of("theme", 1)),
                    () -> assertThat(model(data)).as("the original is unchanged").isEqualTo(model(settings(format))));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("set on a list, a number or null returns an object with only the new field")
        void setOnOtherShapes(@NotNull final Format format) {
            final DynamicOps<Object> ops = format.ops();
            for (final Object shape : List.of(ops.createList(Stream.of(ops.createInt(1))), ops.createInt(5),
                    ops.empty(), ops.createBoolean(true))) {
                final Dynamic<Object> data = new Dynamic<>(ops, shape);
                assertThat(model(data.set("x", data.createString("y")))).as("%s", shape)
                        .isEqualTo(Map.of("x", "y"));
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("a name is taken literally and only at the top level: a dot is part of it")
        void dotIsPartOfTheName(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(field(data, "a.b").asInt().result()).contains(1),
                    () -> assertThat(data.get("b")).isNull(),
                    () -> assertThat(field(field(data.remove("a.b"), "a"), "b").asInt().result()).contains(2));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("set with a value of other ops throws IllegalArgumentException DynamicOps mismatch")
        void setWithOtherOps(@NotNull final Format format) {
            final Format other = format == Format.GSON ? Format.JACKSON_JSON : Format.GSON;
            final Dynamic<Object> data = settings(format);
            final Dynamic<Object> foreign = new Dynamic<>(other.ops(), other.ops().createInt(1));
            assertThatIllegalArgumentException().isThrownBy(() -> data.set("x", foreign))
                    .withMessage("DynamicOps mismatch");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("a chain on a missing field ends with a NullPointerException")
        @SuppressWarnings("NullAway") // The documented failure of an unchecked chain
        void chainOnMissingField(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertThatNullPointerException().isThrownBy(() -> data.get("missing").asString());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("null key, null value and null function are rejected with the parameter name")
        @SuppressWarnings("NullAway") // Passes null on purpose
        void rejectsNull(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThatNullPointerException().isThrownBy(() -> data.get(null))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.has(null))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.getOrEmpty(null))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.getOptional(null))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.remove(null))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.set(null, data))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.set("x", null))
                            .withMessageContaining("newValue"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.update("x", null))
                            .withMessageContaining("updater"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.update(null, d -> d))
                            .withMessageContaining("key"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.createString(null))
                            .withMessageContaining("value"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.createList(null))
                            .withMessageContaining("values"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.convert(null))
                            .withMessageContaining("targetOps"),
                    () -> assertThatNullPointerException().isThrownBy(() -> data.map(null))
                            .withMessageContaining("mapper"),
                    () -> assertThatNullPointerException().isThrownBy(() -> new Dynamic<>(format.ops(), null)),
                    () -> assertThatNullPointerException().isThrownBy(() -> new Dynamic<>(null, data.value())));
        }
    }

    @Nested
    @DisplayName("reading a value")
    class Values {

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("asString: success for text, also empty text; an error for 14, true and null")
        void asString(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            assertAll(
                    () -> assertThat(data.asString().result()).contains("plain"),
                    () -> assertThat(data.createString("").asString().result()).contains(""),
                    () -> assertThat(data.createInt(14).asString().isError()).isTrue(),
                    () -> assertThat(data.createBoolean(true).asString().isError()).isTrue(),
                    () -> assertThat(data.empty().asString().isError()).isTrue());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("asBoolean: success for true and false; an error for \"true\", 1 and null")
        void asBoolean(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            assertAll(
                    () -> assertThat(data.createBoolean(true).asBoolean().result()).contains(true),
                    () -> assertThat(data.createBoolean(false).asBoolean().result()).contains(false),
                    () -> assertThat(data.createString("true").asBoolean().isError()).isTrue(),
                    () -> assertThat(data.createInt(1).asBoolean().isError()).isTrue(),
                    () -> assertThat(data.empty().asBoolean().isError()).isTrue());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("every number method: an error for \"14\", true and null")
        void numbersRejectOtherKinds(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            for (final Dynamic<Object> value : List.of(data.createString("14"), data.createBoolean(true),
                    data.empty(), data.createString("1.5"), data.emptyList(), data.emptyMap())) {
                assertAll(String.valueOf(value.value()),
                        () -> assertThat(value.asNumber().isError()).isTrue(),
                        () -> assertThat(value.asInt().isError()).isTrue(),
                        () -> assertThat(value.asLong().isError()).isTrue(),
                        () -> assertThat(value.asShort().isError()).isTrue(),
                        () -> assertThat(value.asByte().isError()).isTrue(),
                        () -> assertThat(value.asDouble().isError()).isTrue(),
                        () -> assertThat(value.asFloat().isError()).isTrue());
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("a number that does not fit is no error: 3.7 -> 3, 3000000000 -> -1294967296, 1e400 -> infinity")
        void numbersAreCutAndRounded(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            final Dynamic<Object> huge = new Dynamic<>(format.ops(), format.ops().createNumeric(
                    new BigDecimal("1e400")));
            assertAll(
                    () -> assertThat(data.createDouble(3.7).asInt().result()).contains(3),
                    () -> assertThat(data.createDouble(-3.7).asInt().result()).contains(-3),
                    () -> assertThat(data.createLong(3_000_000_000L).asInt().result()).contains(-1_294_967_296),
                    () -> assertThat(data.createInt(300).asByte().result()).contains((byte) 44),
                    () -> assertThat(data.createInt(70_000).asShort().result()).contains((short) 4464),
                    () -> assertThat(huge.asDouble().result()).contains(Double.POSITIVE_INFINITY),
                    () -> assertThat(huge.asFloat().result()).contains(Float.POSITIVE_INFINITY),
                    () -> assertThat(data.createDouble(Double.NaN).asInt().result()).contains(0),
                    () -> assertThat(data.createDouble(1e300).asLong().result()).contains(Long.MAX_VALUE),
                    () -> assertThat(data.createLong(Long.MAX_VALUE).asDouble().result())
                            .contains(9.223372036854775807E18));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("asNumber returns every number as it is stored, with its digits")
        void asNumberKeepsTheValue(@NotNull final Format format) {
            final DynamicOps<Object> ops = format.ops();
            final BigInteger big = new BigInteger("-123456789012345678901234567890");
            final BigDecimal digits = new BigDecimal("3.141592653589793238462643383279502884197");
            assertAll(
                    () -> assertThat(new Dynamic<>(ops, ops.createNumeric(big)).asNumber().result()
                            .map(number -> new BigInteger(number.toString()))).contains(big),
                    () -> assertThat(new Dynamic<>(ops, ops.createNumeric(digits)).asNumber().result()
                            .map(number -> new BigDecimal(number.toString()))).contains(digits),
                    () -> assertThat(new Dynamic<>(ops, ops.createLong(Long.MIN_VALUE)).asLong().result())
                            .contains(Long.MIN_VALUE),
                    () -> assertThat(new Dynamic<>(ops, ops.createDouble(-0.0)).asDouble().result()
                            .map(Double::doubleToRawLongBits)).contains(Double.doubleToRawLongBits(-0.0)));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("asListStream: a list, also an empty one; an error for a single value")
        void asListStream(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            final Dynamic<Object> list = data.createList(Stream.of(data.createInt(1), data.createString("b")));
            assertAll(
                    () -> assertThat(list.asListStream().result().orElseThrow().toList()).hasSize(2),
                    () -> assertThat(data.emptyList().asListStream().result().orElseThrow()).isEmpty(),
                    () -> assertThat(data.asListStream().isError()).isTrue(),
                    () -> assertThat(data.empty().asListStream().isError()).isTrue(),
                    () -> assertThat(data.emptyMap().asListStream().isError()).isTrue());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("asMapStream: an object as pairs of name and value in order; an error for a list")
        void asMapStream(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            final List<String> expected = format.hasNull() ? List.of("theme", "nothing", "a.b", "a", "last")
                    : List.of("theme", "a.b", "a", "last");
            assertAll(
                    () -> assertThat(keys(data)).isEqualTo(expected),
                    () -> assertThat(data.emptyList().asMapStream().isError()).isTrue(),
                    () -> assertThat(data.empty().asMapStream().isError()).isTrue(),
                    () -> assertThat(text(format).asMapStream().isError()).isTrue());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("the five is-methods are false for null, and each is true for its own kind only")
        void isMethods(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            final List<Dynamic<Object>> kinds = List.of(data.createString("s"), data.createInt(1),
                    data.createBoolean(true), data.emptyList(), data.emptyMap(), data.empty());
            for (int i = 0; i < kinds.size(); i++) {
                final Dynamic<Object> value = kinds.get(i);
                assertThat(List.of(value.isString(), value.isNumber(), value.isBoolean(), value.isList(),
                        value.isMap())).as("kind %d: %s", i, value.value())
                        .isEqualTo(List.of(i == 0, i == 1, i == 2, i == 3, i == 4));
            }
        }
    }

    @Nested
    @DisplayName("creating values and the rest")
    class Creation {

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("the create methods use only the format, not the value of the Dynamic")
        void createUsesOnlyTheFormat(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            assertAll(
                    () -> assertThat(data.createString("x").value()).isEqualTo(format.ops().createString("x")),
                    () -> assertThat(data.createInt(1).value()).isEqualTo(format.ops().createInt(1)),
                    () -> assertThat(data.createLong(1L).value()).isEqualTo(format.ops().createLong(1L)),
                    () -> assertThat(data.createShort((short) 1).value()).isEqualTo(
                            format.ops().createShort((short) 1)),
                    () -> assertThat(data.createByte((byte) 1).value()).isEqualTo(format.ops().createByte((byte) 1)),
                    () -> assertThat(data.createDouble(1.5).value()).isEqualTo(format.ops().createDouble(1.5)),
                    () -> assertThat(data.createFloat(1.5f).value()).isEqualTo(format.ops().createFloat(1.5f)),
                    () -> assertThat(data.createBoolean(true).value()).isEqualTo(format.ops().createBoolean(true)),
                    () -> assertThat(data.empty().value()).isEqualTo(format.ops().empty()),
                    () -> assertThat(model(data.emptyList())).isEqualTo(List.of()),
                    () -> assertThat(model(data.emptyMap())).isEqualTo(Map.of()),
                    () -> assertThat(data.createInt(1).ops()).isSameAs(format.ops()));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("createList keeps the order of the stream")
        void createListKeepsOrder(@NotNull final Format format) {
            final Dynamic<Object> data = text(format);
            final Dynamic<Object> list = data.createList(Stream.of(3, 1, 2).map(data::createInt));
            assertThat(model(list)).isEqualTo(List.of(3, 1, 2));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("value() is the tree itself, map applies the function, convert gives another format")
        void valueMapAndConvert(@NotNull final Format format) {
            final Object tree = format.ops().createString("x");
            final Dynamic<Object> data = new Dynamic<>(format.ops(), tree);
            final Dynamic<Object> mapped = data.map(value -> format.ops().createString("y"));
            final Format other = format == Format.GSON ? Format.SNAKE_YAML : Format.GSON;
            final Dynamic<Object> converted = data.convert(other.ops());
            assertAll(
                    () -> assertThat(data.value()).isSameAs(tree),
                    () -> assertThat(data.ops()).isSameAs(format.ops()),
                    () -> assertThat(mapped.asString().result()).contains("y"),
                    () -> assertThat(mapped.ops()).isSameAs(format.ops()),
                    () -> assertThat(converted.ops()).isSameAs(other.ops()),
                    () -> assertThat(converted.asString().result()).contains("x"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Format.class)
        @DisplayName("convert to its own ops returns the same Dynamic, and the pass-through type writes the tree as it is")
        void convertToOwnOps(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            final Object written = Type.PASSTHROUGH.codec().encode(data, format.ops(), format.ops().empty())
                    .result().orElseThrow();
            assertAll(
                    () -> assertThat(data.convert(format.ops())).isSameAs(data),
                    () -> assertThat(written).isSameAs(data.value()));
        }

        @Test
        @DisplayName("TaggedDynamic returns its type and its data, and rejects null")
        @SuppressWarnings("NullAway") // Passes null on purpose
        void taggedDynamic() {
            final Dynamic<Object> data = settings(Format.GSON);
            final TaggedDynamic tagged = new TaggedDynamic(new TypeReference("settings"), data);
            assertAll(
                    () -> assertThat(tagged.type()).isEqualTo(new TypeReference("settings")),
                    () -> assertThat(tagged.value()).isSameAs(data),
                    () -> assertThat(tagged).isEqualTo(new TaggedDynamic(new TypeReference("settings"), data))
                            .hasSameHashCodeAs(new TaggedDynamic(new TypeReference("settings"), data)),
                    () -> assertThat(tagged).isNotEqualTo(new TaggedDynamic(new TypeReference("other"), data)),
                    () -> assertThatNullPointerException().isThrownBy(() -> new TaggedDynamic(null, data))
                            .withMessageContaining("type"),
                    () -> assertThatNullPointerException()
                            .isThrownBy(() -> new TaggedDynamic(new TypeReference("x"), null))
                            .withMessageContaining("value"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = Format.class, names = "SNAKE_YAML", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("a Gson or Jackson tree changed from outside changes the Dynamic with it")
        void treeChangedFromOutside(@NotNull final Format format) {
            final Dynamic<Object> data = settings(format);
            final Object before = model(data);
            Mutator.mutate(format, data.value());
            assertThat(model(data)).isNotEqualTo(before);
        }
    }
}
