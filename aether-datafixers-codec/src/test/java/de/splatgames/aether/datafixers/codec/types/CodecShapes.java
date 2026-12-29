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
import de.splatgames.aether.datafixers.api.codec.MapCodec;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Generates codecs together with values they can write, for round-trip properties.
 *
 * <p>A {@link Shape} is a codec of {@code Object} built from the primitive codecs of {@link Codecs}, lists,
 * optionals, eithers of distinguishable sides, pairs of records, mapped codecs and records of one to eight fields made
 * with {@link RecordCodecBuilder}. A record value is a {@code List<Object>} of its field values.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class CodecShapes {

    private CodecShapes() {
    }

    /**
     * What a written value looks like; two sides of an either must differ in it, so that the either can tell them
     * apart. {@code ANY} reads every value.
     */
    enum Kind { BOOL, NUMBER, STRING, LIST, OBJECT, ANY }

    /**
     * A codec with a generator of values it can write.
     */
    interface Shape {

        /**
         * Returns the codec.
         *
         * @return the codec, never {@code null}
         */
        @NotNull
        Codec<Object> codec();

        /**
         * Generates a value the codec can write.
         *
         * @param gen the generator, must not be {@code null}
         * @return the value, never {@code null}
         */
        @NotNull
        Object value(@NotNull final Gen gen);

        /**
         * Returns what a written value looks like.
         *
         * @return the kind, never {@code null}
         */
        @NotNull
        Kind kind();
    }

    @SuppressWarnings("unchecked")
    @NotNull
    private static Codec<Object> erase(@NotNull final Codec<?> codec) {
        return (Codec<Object>) codec;
    }

    @SuppressWarnings("unchecked")
    @NotNull
    private static MapCodec<Object> erase(@NotNull final MapCodec<?> codec) {
        return (MapCodec<Object>) codec;
    }

    @NotNull
    private static Shape shape(@NotNull final String name, @NotNull final Codec<?> codec, @NotNull final Kind kind,
                               @NotNull final Function<Gen, Object> values) {
        final Codec<Object> erased = erase(codec);
        return new Shape() {
            /**
             * Returns the codec of this shape.
             *
             * @return the codec, never {@code null}
             */
            @NotNull
            @Override
            public Codec<Object> codec() {
                return erased;
            }

            /**
             * Generates a value the codec can write.
             *
             * @param gen the generator to draw from, never {@code null}
             * @return the value, never {@code null}
             */
            @NotNull
            @Override
            public Object value(@NotNull final Gen gen) {
                return values.apply(gen);
            }

            /**
             * Returns what the codec writes.
             *
             * @return the kind, never {@code null}
             */
            @NotNull
            @Override
            public Kind kind() {
                return kind;
            }

            /**
             * Describes the shape, so that a failure names it.
             *
             * @return the description, never {@code null}
             */
            @NotNull
            @Override
            public String toString() {
                return name;
            }
        };
    }

    /**
     * Returns a primitive shape.
     *
     * @param gen the generator, must not be {@code null}
     * @return the shape, never {@code null}
     */
    @NotNull
    static Shape primitive(@NotNull final Gen gen) {
        return switch (gen.nextInt(11)) {
            case 0 -> shape("bool", Codecs.BOOL, Kind.BOOL, Gen::nextBoolean);
            case 1 -> shape("int", Codecs.INT, Kind.NUMBER, Gen::anyInt);
            case 2 -> shape("long", Codecs.LONG, Kind.NUMBER, Gen::anyLong);
            case 3 -> shape("short", Codecs.SHORT, Kind.NUMBER, g -> (short) g.anyInt());
            case 4 -> shape("byte", Codecs.BYTE, Kind.NUMBER, g -> (byte) g.anyInt());
            case 5 -> shape("float", Codecs.FLOAT, Kind.NUMBER, Gen::finiteFloat);
            case 6 -> shape("double", Codecs.DOUBLE, Kind.NUMBER, Gen::finiteDouble);
            case 7 -> shape("nonEmptyString", Codecs.nonEmptyString(), Kind.STRING, g -> "x" + g.string(4));
            case 8 -> {
                final int a = gen.anyInt();
                final int b = gen.anyInt();
                final int min = Math.min(a, b);
                final int max = Math.max(a, b);
                yield shape("intRange[" + min + "," + max + "]", Codecs.intRange(min, max), Kind.NUMBER,
                        g -> (int) (min + Math.floorMod(g.anyLong(), (long) max - min + 1)));
            }
            case 9 -> shape("doubleRange[-1,1]", Codecs.doubleRange(-1.0, 1.0), Kind.NUMBER,
                    g -> g.oneOf(-1.0, 1.0, 0.0, -0.0, 0.5, Double.MIN_VALUE));
            default -> shape("string", Codecs.STRING, Kind.STRING, g -> g.string(6));
        };
    }

    /**
     * Returns a shape of at most the given depth.
     *
     * @param gen   the generator, must not be {@code null}
     * @param depth how deep compound shapes may nest
     * @return the shape, never {@code null}
     */
    @NotNull
    static Shape any(@NotNull final Gen gen, final int depth) {
        if (depth <= 0 || gen.chance(0.3)) {
            return primitive(gen);
        }
        return switch (gen.nextInt(8)) {
            case 0, 1 -> list(any(gen, depth - 1));
            case 2 -> optional(nonOptional(gen, depth - 1));
            case 3 -> either(gen, depth - 1);
            case 4 -> mapped(gen, any(gen, depth - 1));
            case 5 -> pairOfRecords(gen, depth - 1);
            default -> record(gen, depth - 1, "");
        };
    }

    @NotNull
    private static Shape nonOptional(@NotNull final Gen gen, final int depth) {
        while (true) {
            final Shape shape = any(gen, depth);
            if (shape.kind() != Kind.ANY) {
                return shape;
            }
        }
    }

    @NotNull
    static Shape list(@NotNull final Shape element) {
        return shape("list<" + element + ">", element.codec().listOf(), Kind.LIST,
                g -> List.copyOf(g.listOf(4, () -> element.value(g))));
    }

    @NotNull
    static Shape optional(@NotNull final Shape element) {
        return shape("optional<" + element + ">", Codecs.optional(element.codec()), Kind.ANY,
                g -> g.chance(0.3) ? Optional.empty() : Optional.of(element.value(g)));
    }

    @NotNull
    private static Shape either(@NotNull final Gen gen, final int depth) {
        final Shape left = nonOptional(gen, depth);
        Shape right = nonOptional(gen, depth);
        while (right.kind() == left.kind()) {
            right = nonOptional(gen, depth);
        }
        final Shape r = right;
        return shape("either<" + left + "," + right + ">", Codecs.either(left.codec(), right.codec()), Kind.ANY,
                g -> g.nextBoolean() ? Either.left(left.value(g)) : Either.right(r.value(g)));
    }

    /**
     * Wraps a shape in a mapped codec: xmap, flatXmap, comapFlatMap, flatComapMap, withErrorContext or orElse, all
     * with a holder that must survive the round trip.
     */
    @NotNull
    private static Shape mapped(@NotNull final Gen gen, @NotNull final Shape inner) {
        final Codec<Object> codec = inner.codec();
        final Codec<Holder> holder = switch (gen.nextInt(4)) {
            case 0 -> codec.xmap(Holder::new, Holder::value);
            case 1 -> codec.flatXmap(v -> DataResult.success(new Holder(v)), h -> DataResult.success(h.value()));
            case 2 -> codec.comapFlatMap(v -> DataResult.success(new Holder(v)), Holder::value);
            default -> codec.flatComapMap(Holder::new, h -> DataResult.success(h.value()));
        };
        final Codec<Holder> decorated = switch (gen.nextInt(3)) {
            case 0 -> holder.withErrorContext("ctx");
            case 1 -> holder.orElse(holder);
            default -> holder;
        };
        return shape("mapped<" + inner + ">", decorated, inner.kind(), g -> new Holder(inner.value(g)));
    }

    @NotNull
    private static Shape pairOfRecords(@NotNull final Gen gen, final int depth) {
        final RecordShape first = record(gen, depth, "l");
        final RecordShape second = record(gen, depth, "r");
        return shape("pair<" + first + "," + second + ">", Codecs.pair(first.mapCodec().codec(),
                        second.mapCodec().codec()), Kind.OBJECT,
                g -> Pair.of(first.value(g), second.value(g)));
    }

    /**
     * Returns a record shape of one to eight fields whose names start with the given prefix.
     *
     * @param gen    the generator, must not be {@code null}
     * @param depth  how deep the field shapes may nest
     * @param prefix the prefix of every field name, must not be {@code null}
     * @return the record shape, never {@code null}
     */
    @NotNull
    static RecordShape record(@NotNull final Gen gen, final int depth, @NotNull final String prefix) {
        final int size = gen.between(1, 8);
        final List<FieldShape> fields = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            final String name = prefix + "f" + i + "_" + gen.name();
            final Shape shape = any(gen, depth);
            final FieldShape field = switch (gen.nextInt(4)) {
                case 0 -> FieldShape.optional(name, shape);
                case 1 -> FieldShape.withDefault(name, shape, shape.value(gen));
                default -> FieldShape.required(name, shape);
            };
            fields.add(field);
        }
        return new RecordShape(List.copyOf(fields));
    }

    /**
     * One field of a generated record.
     *
     * @param name  the field name
     * @param codec the map codec of the field
     * @param shape the shape of the field value
     * @param mode  how the field is read: required, optional or with a default
     * @param fallback the default for mode {@code default}, else {@code null}
     */
    record FieldShape(@NotNull String name, @NotNull MapCodec<Object> codec, @NotNull Shape shape,
                      @NotNull String mode, @Nullable Object fallback) {

        @NotNull
        static FieldShape required(@NotNull final String name, @NotNull final Shape shape) {
            return new FieldShape(name, shape.codec().fieldOf(name), shape, "required", null);
        }

        @NotNull
        static FieldShape optional(@NotNull final String name, @NotNull final Shape shape) {
            return new FieldShape(name, erase(shape.codec().optionalFieldOf(name)), shape, "optional", null);
        }

        @NotNull
        static FieldShape withDefault(@NotNull final String name, @NotNull final Shape shape,
                                      @NotNull final Object fallback) {
            return new FieldShape(name, shape.codec().optionalFieldOf(name, fallback), shape, "default", fallback);
        }

        @NotNull
        Object value(@NotNull final Gen gen) {
            return switch (this.mode) {
                case "optional" -> gen.chance(0.3) ? Optional.empty() : Optional.of(this.shape.value(gen));
                case "default" -> gen.chance(0.3) ? this.fallback : this.shape.value(gen);
                default -> this.shape.value(gen);
            };
        }

        /**
         * Describes the shape, so that a failure names it.
         *
         * @return the description, never {@code null}
         */
        @NotNull
        @Override
        public String toString() {
            return this.name + (this.mode.equals("required") ? "" : "?" + this.mode) + ":" + this.shape;
        }
    }

    /**
     * A generated record: a list of fields, written as one object; its value is the list of field values.
     *
     * @param fields the fields, one to eight
     */
    record RecordShape(@NotNull List<FieldShape> fields) implements Shape {

        @NotNull
        MapCodec<Object> mapCodec() {
            return erase(RecordCodecBuilder.<List<Object>>mapCodec(this::group));
        }

        @NotNull
        private RecordCodecBuilder.Field<List<Object>, Object> field(final int index) {
            return this.fields.get(index).codec().forGetter(l -> l.get(index));
        }

        @NotNull
        private MapCodec<List<Object>> group(@NotNull final RecordCodecBuilder.Instance<List<Object>> i) {
            return switch (this.fields.size()) {
                case 1 -> i.group(field(0)).apply(i, List::of);
                case 2 -> i.group(field(0), field(1)).apply(i, List::of);
                case 3 -> i.group(field(0), field(1), field(2)).apply(i, List::of);
                case 4 -> i.group(field(0), field(1), field(2), field(3)).apply(i, List::of);
                case 5 -> i.group(field(0), field(1), field(2), field(3), field(4)).apply(i, List::of);
                case 6 -> i.group(field(0), field(1), field(2), field(3), field(4), field(5)).apply(i, List::of);
                case 7 -> i.group(field(0), field(1), field(2), field(3), field(4), field(5), field(6))
                        .apply(i, List::of);
                default -> i.group(field(0), field(1), field(2), field(3), field(4), field(5), field(6), field(7))
                        .apply(i, List::of);
            };
        }

        /**
         * Returns the codec of this shape.
         *
         * @return the codec, never {@code null}
         */
        @NotNull
        @Override
        public Codec<Object> codec() {
            return mapCodec().codec();
        }

        /**
         * Generates a value the codec can write.
         *
         * @param gen the generator to draw from, never {@code null}
         * @return the value, never {@code null}
         */
        @NotNull
        @Override
        public Object value(@NotNull final Gen gen) {
            final List<Object> values = new ArrayList<>();
            for (final FieldShape field : this.fields) {
                values.add(field.value(gen));
            }
            return List.copyOf(values);
        }

        /**
         * Returns what the codec writes.
         *
         * @return the kind, never {@code null}
         */
        @NotNull
        @Override
        public Kind kind() {
            return Kind.OBJECT;
        }

        /**
         * Describes the shape, so that a failure names it.
         *
         * @return the description, never {@code null}
         */
        @NotNull
        @Override
        public String toString() {
            return "record" + this.fields;
        }
    }

    /**
     * A value wrapped by a mapped codec.
     *
     * @param value the wrapped value
     */
    record Holder(@NotNull Object value) {
    }
}
