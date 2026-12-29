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

package de.splatgames.aether.datafixers.api.type;

import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.testsupport.Gen;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contract of {@link Type.TaggedChoiceType}: reading by tag, writing with the tag of the pair, and a description
 * that does not depend on the order in which the choices were given.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Type.taggedChoice")
class TaggedChoiceTypeTest {

    private static final String SEEDS = "de.splatgames.aether.datafixers.api.testsupport.Gen#seeds";

    @NotNull
    private static Type<Pair<String, Dynamic<?>>> entity() {
        final Map<String, Type<?>> choices = new LinkedHashMap<>();
        choices.put("player", Type.field("name", Type.STRING));
        choices.put("monster", Type.field("hostile", Type.BOOL));
        return Type.taggedChoice("type", choices);
    }

    @NotNull
    private static Dynamic<Object> dynamic(@NotNull final Object value) {
        return new Dynamic<>(TestOps.INSTANCE, value);
    }

    @Nested
    @DisplayName("reading")
    class Reading {

        @Test
        @DisplayName("returns the tag and the whole object, tag field included")
        void returnsTagAndWholeObject() {
            final Map<String, Object> data = Map.of("type", "player", "name", "Alice");

            final Pair<String, Dynamic<?>> read = entity().read(dynamic(data)).result().orElseThrow();

            assertThat(read.first()).isEqualTo("player");
            assertThat(java.util.Objects.requireNonNull(read.second()).value()).isEqualTo(data);
        }

        @Test
        @DisplayName("is an error for a missing tag, a tag that is no text and an unknown tag")
        void rejectsBadTags() {
            assertThat(entity().read(dynamic(Map.of("name", "Alice"))).error()).contains("Missing tag field: type");
            assertThat(entity().read(dynamic(Map.of("type", 3))).error()).contains("Tag field is not a string");
            assertThat(entity().read(dynamic(Map.of("type", "ghost"))).error()).contains("Unknown tag value: a text of 5 characters, expected one of: monster, player");
        }

        @Test
        @DisplayName("is an error, not an exception, for data that is no object")
        void rejectsNonObjects() {
            for (final Object data : List.of("text", 7, List.of(1), true)) {
                assertThat(entity().read(dynamic(data)).isError()).as("%s", data).isTrue();
            }
        }

        @Test
        @DisplayName("passes a field of a wrong type on unchecked, as documented")
        void doesNotCheckContent() {
            final Map<String, Object> data = Map.of("type", "player", "name", 42);

            assertThat(entity().read(dynamic(data)).result()).isPresent();
        }
    }

    @Nested
    @DisplayName("writing")
    class Writing {

        @Test
        @DisplayName("the tag of the pair replaces the tag in the data")
        void tagOfPairWins() {
            final Dynamic<Object> data = dynamic(Map.of("type", "player", "name", "Alice"));

            final Object written = entity().write(Pair.of("monster", data), TestOps.INSTANCE)
                    .result().orElseThrow().value();

            assertThat(written).isEqualTo(Map.of("type", "monster", "name", "Alice"));
        }

        @Test
        @DisplayName("adds the tag to data without one, and rejects an unknown tag and data that is no object")
        void addsTagAndRejectsBadInput() {
            assertThat(entity().write(Pair.of("player", dynamic(Map.of("name", "A"))), TestOps.INSTANCE)
                    .result().orElseThrow().value()).isEqualTo(Map.of("type", "player", "name", "A"));
            assertThat(entity().write(Pair.of("ghost", dynamic(Map.of())), TestOps.INSTANCE).error())
                    .contains("Unknown tag: a text of 5 characters, expected one of: monster, player");
            assertThat(entity().write(Pair.of("player", dynamic("text")), TestOps.INSTANCE).isError()).isTrue();
        }
    }

    @Nested
    @DisplayName("choices")
    class Choices {

        @Test
        @DisplayName("rejects null arguments and copies the map")
        @SuppressWarnings("NullAway")
        void rejectsNullAndCopies() {
            final Map<String, Type<?>> choices = new LinkedHashMap<>();
            choices.put("a", Type.INT);
            final Type.TaggedChoiceType type = (Type.TaggedChoiceType) Type.taggedChoice("k", choices);
            choices.put("b", Type.STRING);

            assertThat(type.choices()).containsOnlyKeys("a");
            assertThat(type.getChoice("a")).isSameAs(Type.INT);
            assertThat(type.getChoice("b")).isNull();
            assertThat(type.tagField()).isEqualTo("k");
            assertThatThrownBy(() -> type.choices().put("c", Type.BOOL))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> Type.taggedChoice(null, Map.of())).isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("tagField");
            assertThatThrownBy(() -> Type.taggedChoice("k", null)).isInstanceOf(NullPointerException.class)
                    .hasMessageContaining("choices");
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource(SEEDS)
        @DisplayName("describe, choices and children list the variants sorted by tag, whatever order they came in")
        void orderIsStable(final long seed) {
            Gen.forAll(seed, 50, (gen, i) -> {
                final List<String> tags = new ArrayList<>(List.copyOf(new java.util.LinkedHashSet<>(
                        gen.listOf(8, gen::name))));
                tags.add("z" + i);
                final Map<String, Type<?>> forward = new LinkedHashMap<>();
                final Map<String, TypeTemplate> templates = new LinkedHashMap<>();
                for (final String tag : tags) {
                    forward.put(tag, Type.named("T" + tag, Type.INT));
                    templates.put(tag, DSL.named("T" + tag, DSL.intType()));
                }
                final List<String> shuffled = new ArrayList<>(tags);
                Collections.shuffle(shuffled, new java.util.Random(seed + i));
                final Map<String, Type<?>> backward = new LinkedHashMap<>();
                shuffled.forEach(tag -> backward.put(tag, forward.get(tag)));
                final List<String> sorted = tags.stream().sorted().toList();

                final Type.TaggedChoiceType first = (Type.TaggedChoiceType) Type.taggedChoice("kind", forward);
                final Type.TaggedChoiceType second = (Type.TaggedChoiceType) Type.taggedChoice("kind", backward);
                final Type<?> fromTemplate = DSL.taggedChoice("kind", templates).apply(TypeFamily.empty());

                assertThat(first.describe()).isEqualTo(second.describe()).isEqualTo(fromTemplate.describe());
                assertThat(List.copyOf(first.choices().keySet())).isEqualTo(sorted);
                assertThat(first.children()).containsExactlyElementsOf(
                        sorted.stream().<Type<?>>map(forward::get).toList());
                assertThat(first.describe()).startsWith("TaggedChoice<kind>{" + sorted.get(0) + " -> ");
                assertThat(DSL.taggedChoice("kind", templates).describe())
                        .startsWith("TaggedChoice<kind>{" + sorted.get(0) + " -> ");
            });
        }
    }
}
