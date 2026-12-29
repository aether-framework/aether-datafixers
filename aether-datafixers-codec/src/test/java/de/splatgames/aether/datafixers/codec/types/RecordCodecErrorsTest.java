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
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Errors of record codecs")
class RecordCodecErrorsTest {

    private static final String FORMATS = "de.splatgames.aether.datafixers.codec.types.Formats#all";
    private static final List<String> NO_OBJECTS = List.of("\"text\"", "[1,2]", "7", "true", "null");

    record Settings(Optional<String> author, int fontSize) {
        static final MapCodec<Settings> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codecs.STRING.optionalFieldOf("author").forGetter(Settings::author),
                Codecs.INT.optionalFieldOf("fontSize", 12).forGetter(Settings::fontSize)
        ).apply(i, Settings::new));
        static final Codec<Settings> CODEC = MAP_CODEC.codec();
        static final Settings DEFAULTS = new Settings(Optional.empty(), 12);
    }

    record Recent(List<String> recent, String theme, int size) {
        static final Codec<Recent> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.STRING.listOf().fieldOf("recent").forGetter(Recent::recent),
                Codecs.STRING.fieldOf("theme").forGetter(Recent::theme),
                Codecs.INT.fieldOf("size").forGetter(Recent::size)
        ).apply(i, Recent::new));
    }

    record Two(List<String> recent, String theme) {
        static final Codec<Two> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.STRING.listOf().fieldOf("recent").forGetter(Two::recent),
                Codecs.STRING.fieldOf("theme").forGetter(Two::theme)
        ).apply(i, Two::new));
    }

    record Player(String name) {
        static final Codec<Player> CODEC = RecordCodecBuilder.create(i ->
                i.group(Codecs.STRING.fieldOf("name").forGetter(Player::name)).apply(i, Player::new));

        Player {
            if (name.isEmpty()) {
                throw new IllegalArgumentException("name must not be empty");
            }
        }
    }

    record NonEmpty(List<Integer> values, int size) {
        static final Codec<NonEmpty> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.INT.listOf().fieldOf("values").forGetter(NonEmpty::values),
                Codecs.INT.fieldOf("size").forGetter(NonEmpty::size)
        ).apply(i, NonEmpty::new));

        NonEmpty {
            if (values.isEmpty()) {
                throw new IllegalStateException();
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("data that is not an object is an error, an empty object is not")
    void dataThatIsNoObject(final String format, final Function<String, Dynamic<?>> json) {
        final Codec<Integer> required = Codecs.INT.fieldOf("fontSize").codec();
        for (final String text : NO_OBJECTS) {
            assertThat(Settings.CODEC.parse(json.apply(text)).error().orElseThrow()).as(text).contains("object");
            assertThat(required.parse(json.apply(text)).error().orElseThrow()).as(text)
                    .contains("object").doesNotContain("Missing field");
        }
        assertThat(Settings.CODEC.parse(json.apply("7")).error().orElseThrow()).endsWith(": a number");
        assertThat(Settings.CODEC.parse(json.apply("{}")).result()).contains(Settings.DEFAULTS);
        assertThat(required.parse(json.apply("{}")).error()).contains("Missing field: fontSize");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("the shape is checked inside optional fields, flat map codecs keep working")
    void nestedShapes(final String format, final Function<String, Dynamic<?>> json) {
        final Codec<Optional<Settings>> outer = Settings.CODEC.optionalFieldOf("settings").codec();
        assertThat(outer.parse(json.apply("{\"settings\":[1]}")).isError()).isTrue();
        assertThat(outer.parse(json.apply("{\"settings\":{}}")).result()).contains(Optional.of(Settings.DEFAULTS));
        assertThat(outer.parse(json.apply("{}")).result()).contains(Optional.empty());

        record Flat(String title, Settings settings) {
        }
        final Codec<Flat> flat = RecordCodecBuilder.create(i -> i.group(
                Codecs.STRING.fieldOf("title").forGetter(Flat::title),
                Settings.MAP_CODEC.forGetter(Flat::settings)
        ).apply(i, Flat::new));
        assertThat(flat.parse(json.apply("{\"title\":\"t\",\"fontSize\":9}")).result())
                .contains(new Flat("t", new Settings(Optional.empty(), 9)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource(FORMATS)
    @DisplayName("a bad list entry and another bad field give one error with both messages and no partial value")
    void badEntryAndBadField(final String format, final Function<String, Dynamic<?>> json) {
        final DataResult<Recent> three = Recent.CODEC.parse(json.apply("{\"recent\":[\"a\",7],\"size\":1}"));
        assertThat(three.error().orElseThrow()).contains("Not a string: number").contains("Missing field: theme");
        assertThat(three.partialResult()).isEmpty();
        assertThat(three.promotePartial(message -> { }).isError()).isTrue();

        final DataResult<Two> two = Two.CODEC.parse(json.apply("{\"recent\":[\"a\",7],\"theme\":1}"));
        assertThat(two.error().orElseThrow().split("Not a string: number", -1)).as("one message per bad value").hasSize(3);
        assertThat(two.partialResult()).isEmpty();

        final DataResult<Recent> partial =
                Recent.CODEC.parse(json.apply("{\"recent\":[\"a\",7],\"theme\":\"t\",\"size\":1}"));
        assertThat(partial.isError()).isTrue();
        assertThat(partial.partialResult()).contains(new Recent(List.of("a"), "t", 1));
    }

    @Test
    @DisplayName("an exception of the record constructor is an error with its message")
    void constructorThrows() {
        assertThat(Player.CODEC.parse(Formats.gson("{\"name\":\"\"}")).error()).contains("name must not be empty");
        assertThat(Player.CODEC.listOf().parse(Formats.gson("[{\"name\":\"a\"},{\"name\":\"\"}]"))
                .partialResult()).contains(List.of(new Player("a")));
        assertThat(NonEmpty.CODEC.parse(Formats.gson("{\"values\":[],\"size\":0}")).error())
                .contains("java.lang.IllegalStateException");
    }

    @Test
    @DisplayName("a constructor that rejects the partial values leaves the first error without a partial value")
    void constructorThrowsForPartialValues() {
        final DataResult<NonEmpty> result = NonEmpty.CODEC.parse(Formats.gson("{\"values\":[\"x\"],\"size\":0}"));

        assertThat(result.error().orElseThrow()).contains("Not a number: string");
        assertThat(result.partialResult()).isEmpty();
    }

    @Test
    @DisplayName("an Error of the constructor is not caught")
    void errorsAreNotCaught() {
        final Codec<Integer> codec = RecordCodecBuilder.create(i ->
                i.group(Codecs.INT.fieldOf("a").<Integer>forGetter(v -> v)).apply(i, v -> {
                    throw new AssertionError("boom");
                }));

        assertThatThrownBy(() -> codec.parse(Formats.gson("{\"a\":1}"))).isInstanceOf(AssertionError.class);
    }

    @Test
    @DisplayName("the constructor guard covers records of every size")
    void everySize() {
        final Dynamic<?> data = Formats.gson("{\"a\":1}");
        final RecordCodecBuilder.Field<Integer, Integer> f = Codecs.INT.fieldOf("a").forGetter(v -> v);
        final List<Codec<Integer>> codecs = List.of(
                RecordCodecBuilder.create(i -> i.group(f).apply(i, a -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f).apply(i, (a, b) -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f, f).apply(i, (a, b, c) -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f, f, f).apply(i, (a, b, c, d) -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f, f, f, f).apply(i, (a, b, c, d, e) -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f, f, f, f, f).apply(i, (a, b, c, d, e, g) -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f, f, f, f, f, f)
                        .apply(i, (a, b, c, d, e, g, h) -> fail())),
                RecordCodecBuilder.create(i -> i.group(f, f, f, f, f, f, f, f)
                        .apply(i, (a, b, c, d, e, g, h, j) -> fail())));

        assertThat(codecs).allSatisfy(codec -> assertThat(codec.parse(data).error()).contains("no"));
    }

    private static Integer fail() {
        throw new IllegalArgumentException("no");
    }
}
