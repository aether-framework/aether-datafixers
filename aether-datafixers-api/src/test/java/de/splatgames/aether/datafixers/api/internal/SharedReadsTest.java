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

package de.splatgames.aether.datafixers.api.internal;

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.Decoder;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that the list and field codecs let the operations of a format with shared lists and maps count the input
 * once per read, before they read it.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("SharedReads")
class SharedReadsTest {

    private static final Codec<List<List<String>>> LISTS = Codecs.list(Codecs.list(Codecs.STRING));

    @Test
    @DisplayName("a list codec counts the outermost list once, and not the lists inside it")
    void countsOutermostOnce() {
        final CountingOps ops = new CountingOps(null);
        final Object input = List.of(List.of("a", "b"), List.of("c"));

        final DataResult<List<List<String>>> result = LISTS.parse(ops, input);

        assertThat(result.result()).contains(List.of(List.of("a", "b"), List.of("c")));
        assertThat(ops.counted).containsExactly(input);
    }

    @Test
    @DisplayName("a refusal is the error result of the list codec, and no list is read")
    void refusalOfList() {
        final CountingOps ops = new CountingOps("too many places");

        final DataResult<List<List<String>>> result = LISTS.parse(ops, List.of(List.of("a")));

        assertThat(result.error()).contains("too many places");
        assertThat(ops.listsRead).isZero();
    }

    @Test
    @DisplayName("fieldOf and optionalFieldOf return the refusal of the value of their field, also by a direct decode")
    void refusalOfFields() {
        final CountingOps ops = new CountingOps("too many places");
        final Object value = List.of("a");
        final Object map = Map.of("name", value);
        final Codec<List<String>> names = Codecs.list(Codecs.STRING);

        final DataResult<List<String>> field = names.fieldOf("name").decode(ops, map);
        final DataResult<Optional<List<String>>> optional = names.optionalFieldOf("name").decode(ops, map);

        assertThat(field.error()).contains("too many places");
        assertThat(optional.error()).contains("too many places");
        assertThat(ops.counted).containsExactly(value, value);
        assertThat(ops.listsRead).isZero();
    }

    @Test
    @DisplayName("a field read counts only the value of its field, not the rest of the map")
    void fieldReadCountsItsValueOnly() {
        final CountingOps ops = new CountingOps(null);
        final Object version = List.of("1");
        final Object map = Map.of("version", version, "items", List.of(List.of("a"), List.of("b")));

        final DataResult<List<String>> result = Codecs.list(Codecs.STRING).fieldOf("version").codec()
                .parse(ops, map);

        assertThat(result.result()).contains(List.of("1"));
        assertThat(ops.counted).containsExactly(version);
    }

    @Test
    @DisplayName("within one read, the maps of a list are not counted again when several fields read them")
    void innerMapsNotCountedAgain() {
        final CountingOps ops = new CountingOps(null);
        final Object input = List.of(Map.of("a", "1", "b", "2"), Map.of("a", "3", "b", "4"));

        final DataResult<List<Pair<String, String>>> result = Codecs.list(record()).parse(ops, input);

        assertThat(result.result()).contains(List.of(Pair.of("1", "2"), Pair.of("3", "4")));
        assertThat(ops.counted).containsExactly(input);
    }

    @Test
    @DisplayName("the fields of a record count each their own value, by parse and by a direct decode")
    void recordFieldsCountTheirValues() {
        final CountingOps ops = new CountingOps(null);
        final Object map = Map.of("a", "1", "b", "2");

        final DataResult<Pair<String, String>> parsed = record().parse(ops, map);
        final DataResult<Pair<Pair<String, String>, Object>> decoded = record().decode(ops, map);

        assertThat(parsed.result()).contains(Pair.of("1", "2"));
        assertThat(decoded.result().orElseThrow().first()).isEqualTo(Pair.of("1", "2"));
        assertThat(ops.counted).containsExactly("1", "2", "1", "2");
    }

    @Test
    @DisplayName("parts that a decoder of the application reads with the list codec are each counted")
    void partsCounted() {
        final CountingOps ops = new CountingOps(null);
        final Object x = List.of("a");
        final Object y = List.of("b");
        final Decoder<List<String>> both = new Decoder<>() {
            @NotNull
            @Override
            public <T> DataResult<Pair<List<String>, T>> decode(@NotNull final DynamicOps<T> o, @NotNull final T in) {
                final List<String> first = Codecs.list(Codecs.STRING).parse(o, o.get(in, "x")).result().orElseThrow();
                final List<String> second = Codecs.list(Codecs.STRING).parse(o, o.get(in, "y")).result().orElseThrow();
                return DataResult.success(Pair.of(List.of(first.get(0), second.get(0)), in));
            }
        };

        final Object input = Map.of("x", x, "y", y);

        final DataResult<List<String>> result = both.parse(ops, input);
        final DataResult<Pair<List<String>, Object>> decoded = both.decode(ops, input);

        assertThat(result.result()).contains(List.of("a", "b"));
        assertThat(decoded.result().orElseThrow().first()).isEqualTo(List.of("a", "b"));
        assertThat(ops.counted).containsExactly(x, y, x, y);
    }

    @Test
    @DisplayName("operations without shared lists and maps are not asked")
    void otherOperationsNotAsked() {
        final DataResult<List<List<String>>> result = LISTS.parse(TestOps.INSTANCE, List.of(List.of("a")));

        assertThat(result.result()).contains(List.of(List.of("a")));
    }

    @Test
    @DisplayName("after a codec throws inside a read, the next read on the thread counts its input again")
    void countsAgainAfterException() {
        final CountingOps ops = new CountingOps(null);
        final Codec<List<String>> failing = Codecs.list(Codecs.STRING.xmap(s -> {
            throw new IllegalStateException("broken");
        }, s -> s));
        final Object first = List.of("a");
        final Object second = List.of("b");

        assertThatThrownBy(() -> failing.parse(ops, first)).isInstanceOf(IllegalStateException.class);
        final DataResult<List<String>> result = Codecs.list(Codecs.STRING).parse(ops, second);

        assertThat(result.result()).contains(List.of("b"));
        assertThat(ops.counted).containsExactly(first, second);
    }

    @Test
    @DisplayName("after a refusal, the next read on the thread counts its input again")
    void countsAgainAfterRefusal() {
        final CountingOps refusing = new CountingOps("too many places");
        final CountingOps accepting = new CountingOps(null);
        final Object input = List.of(List.of("a"));

        final DataResult<List<List<String>>> refused = LISTS.parse(refusing, input);
        final DataResult<List<List<String>>> read = LISTS.parse(accepting, input);

        assertThat(refused.error()).contains("too many places");
        assertThat(read.result()).contains(List.of(List.of("a")));
        assertThat(accepting.counted).containsExactly(input);
    }

    @Test
    @DisplayName("the reads of one parse, and of one direct decode of a record, share one tally")
    void parseSharesOneTally() {
        final CountingOps parsing = new CountingOps(null);
        final CountingOps decoding = new CountingOps(null);
        final Object map = Map.of("a", "1", "b", "2");

        record().parse(parsing, map);
        record().decode(decoding, map);

        assertThat(parsing.tallies).isOne();
        assertThat(parsing.counted).containsExactly("1", "2");
        assertThat(decoding.tallies).isOne();
        assertThat(decoding.counted).containsExactly("1", "2");
    }

    @Test
    @DisplayName("a parse inside a parse joins its tally, and the next parse starts a new one")
    void nestedParseJoins() {
        final CountingOps ops = new CountingOps(null);
        final Object x = List.of("a");
        final Decoder<String> inner = new Decoder<>() {
            @NotNull
            @Override
            public <T> DataResult<Pair<String, T>> decode(@NotNull final DynamicOps<T> o, @NotNull final T in) {
                final List<String> read = Codecs.list(Codecs.STRING).parse(o, o.get(in, "x")).result().orElseThrow();
                return DataResult.success(Pair.of(read.get(0), in));
            }
        };
        final Object input = Map.of("x", x);

        inner.parse(ops, input);
        inner.parse(ops, input);

        assertThat(ops.tallies).isEqualTo(2);
        assertThat(ops.counted).containsExactly(x, x);
    }

    @Test
    @DisplayName("parse rejects null operations and checks nothing for other operations")
    void parseRejectsNull() {
        assertThatThrownBy(() -> SharedReads.parse(null))
                .isInstanceOf(NullPointerException.class).hasMessage("ops must not be null");
        final SharedReads parse = SharedReads.parse(TestOps.INSTANCE);
        assertThat(parse.refusal()).isNull();
        parse.leave();
    }

    @Test
    @DisplayName("enter rejects null")
    void enterRejectsNull() {
        assertThatThrownBy(() -> SharedReads.enter(null, "a"))
                .isInstanceOf(NullPointerException.class).hasMessage("ops must not be null");
        assertThatThrownBy(() -> SharedReads.enter(TestOps.INSTANCE, null))
                .isInstanceOf(NullPointerException.class).hasMessage("input must not be null");
    }

    /**
     * Returns a record codec of two text fields, {@code a} and {@code b}.
     */
    @NotNull
    private static Codec<Pair<String, String>> record() {
        return RecordCodecBuilder.create(instance -> instance.group(
                Codecs.STRING.fieldOf("a").forGetter(Pair::first),
                Codecs.STRING.fieldOf("b").forGetter(Pair::second)
        ).apply(instance, Pair::of));
    }

    /**
     * The operations of {@link TestOps} as a format with shared lists and maps: they record each input that they
     * count, and refuse it with a fixed message if one is given.
     */
    private static final class CountingOps implements DynamicOps<Object>, SharedReads.Source<Object> {

        private final TestOps ops = TestOps.INSTANCE;

        @Nullable
        private final String refusal;

        private final List<Object> counted = new ArrayList<>();

        private int listsRead;

        private int fieldsRead;

        private int tallies;

        CountingOps(@Nullable final String refusal) {
            this.refusal = refusal;
        }

        @NotNull
        @Override
        public SharedReads.Tally<Object> newTally() {
            this.tallies++;
            return input -> {
                this.counted.add(input);
                return this.refusal;
            };
        }

        @NotNull
        @Override
        public DataResult<Stream<Object>> getList(@NotNull final Object input) {
            this.listsRead++;
            return this.ops.getList(input);
        }

        @Nullable
        @Override
        public Object get(@NotNull final Object value, @NotNull final String key) {
            this.fieldsRead++;
            return this.ops.get(value, key);
        }

        @NotNull
        @Override
        public Object empty() {
            return this.ops.empty();
        }

        @NotNull
        @Override
        public Object emptyMap() {
            return this.ops.emptyMap();
        }

        @NotNull
        @Override
        public Object emptyList() {
            return this.ops.emptyList();
        }

        @Override
        public boolean isMap(@NotNull final Object value) {
            return this.ops.isMap(value);
        }

        @Override
        public boolean isList(@NotNull final Object value) {
            return this.ops.isList(value);
        }

        @Override
        public boolean isString(@NotNull final Object value) {
            return this.ops.isString(value);
        }

        @Override
        public boolean isNumber(@NotNull final Object value) {
            return this.ops.isNumber(value);
        }

        @Override
        public boolean isBoolean(@NotNull final Object value) {
            return this.ops.isBoolean(value);
        }

        @NotNull
        @Override
        public Object createString(@NotNull final String value) {
            return this.ops.createString(value);
        }

        @NotNull
        @Override
        public Object createInt(final int value) {
            return this.ops.createInt(value);
        }

        @NotNull
        @Override
        public Object createLong(final long value) {
            return this.ops.createLong(value);
        }

        @NotNull
        @Override
        public Object createFloat(final float value) {
            return this.ops.createFloat(value);
        }

        @NotNull
        @Override
        public Object createDouble(final double value) {
            return this.ops.createDouble(value);
        }

        @NotNull
        @Override
        public Object createByte(final byte value) {
            return this.ops.createByte(value);
        }

        @NotNull
        @Override
        public Object createShort(final short value) {
            return this.ops.createShort(value);
        }

        @NotNull
        @Override
        public Object createBoolean(final boolean value) {
            return this.ops.createBoolean(value);
        }

        @NotNull
        @Override
        public Object createNumeric(@NotNull final Number value) {
            return this.ops.createNumeric(value);
        }

        @NotNull
        @Override
        public DataResult<String> getStringValue(@NotNull final Object input) {
            return this.ops.getStringValue(input);
        }

        @NotNull
        @Override
        public DataResult<Number> getNumberValue(@NotNull final Object input) {
            return this.ops.getNumberValue(input);
        }

        @NotNull
        @Override
        public DataResult<Boolean> getBooleanValue(@NotNull final Object input) {
            return this.ops.getBooleanValue(input);
        }

        @NotNull
        @Override
        public Object createList(@NotNull final Stream<Object> values) {
            return this.ops.createList(values);
        }

        @NotNull
        @Override
        public DataResult<Object> mergeToList(@NotNull final Object list, @NotNull final Object value) {
            return this.ops.mergeToList(list, value);
        }

        @NotNull
        @Override
        public Object set(@NotNull final Object value, @NotNull final String key, @NotNull final Object newValue) {
            return this.ops.set(value, key, newValue);
        }

        @NotNull
        @Override
        public Object remove(@NotNull final Object value, @NotNull final String key) {
            return this.ops.remove(value, key);
        }

        @Override
        public boolean has(@NotNull final Object value, @NotNull final String key) {
            return this.ops.has(value, key);
        }

        @NotNull
        @Override
        public Object createMap(@NotNull final Stream<Pair<Object, Object>> entries) {
            return this.ops.createMap(entries);
        }

        @NotNull
        @Override
        public DataResult<Stream<Pair<Object, Object>>> getMapEntries(@NotNull final Object input) {
            return this.ops.getMapEntries(input);
        }

        @NotNull
        @Override
        public DataResult<Object> mergeToMap(@NotNull final Object map, @NotNull final Object key,
                                             @NotNull final Object value) {
            return this.ops.mergeToMap(map, key, value);
        }

        @NotNull
        @Override
        public DataResult<Object> mergeToMap(@NotNull final Object map, @NotNull final Object other) {
            return this.ops.mergeToMap(map, other);
        }

        @NotNull
        @Override
        public <U> Object convertTo(@NotNull final DynamicOps<U> source, @NotNull final U input) {
            return this.ops.convertTo(source, input);
        }
    }
}
