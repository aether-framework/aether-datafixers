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

import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlReadSmallHeapTest.Folder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Calls {@code decode} of every codec of the library that reads more than one value directly, without
 * {@link Codec#parse} around it, on SnakeYAML data with aliases beyond {@link SnakeYamlOps#MAX_REPEATED_VALUES}.
 * Each of them has to return the error result of a conversion instead of reading the values at every place.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("A direct decode of the codecs of the library on SnakeYAML data with aliases")
class SnakeYamlDirectDecodeTest {

    private static final String REFUSAL =
            "Lists, maps or sets that occur more than once would make more than 10000000 values again";

    private static final SnakeYamlOps OPS = SnakeYamlOps.INSTANCE;

    /** 21 levels of folders, about 12.6 million values at all places. */
    private static final Object TREE = SnakeYamlReadSmallHeapTest.tree(21);

    /** 23 levels of lists, about 16.8 million values at all places. */
    private static final Object LISTS = nestedLists(23);

    private static final Codec<List<List<List<Integer>>>> LIST_CODEC =
            Codecs.list(Codecs.list(Codecs.list(Codecs.INT)));

    /**
     * Asserts that a result is the error of a conversion, once or for each field or alternative that read the data.
     */
    private static void assertRefused(@NotNull final DataResult<?> result) {
        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message
                .replace("Neither left nor right codec matched: ", "").replace("lists: ", "").replace(REFUSAL, "")
                .replace("; ", "").replace(" / ", "")).as(message).isEmpty());
    }

    @Nested
    @DisplayName("on data that passed through wrap")
    class Wrapped {

        private final Object tree = SnakeYamlOps.wrap(TREE);

        private final Object lists = SnakeYamlOps.wrap(LISTS);

        @Test
        @DisplayName("codecs of Codecs: list, optional, either, pair")
        void codecs() {
            assertAllCodecs(this.tree, this.lists);
        }

        @Test
        @DisplayName("types of DSL: list, and, or, optional, field, optionalField, named, recursive")
        void types() {
            assertAllTypes(this.tree, this.lists);
        }
    }

    @Nested
    @DisplayName("on data straight from SnakeYAML")
    class Unwrapped {

        @Test
        @DisplayName("codecs of Codecs: list, optional, either, pair")
        void codecs() {
            assertAllCodecs(TREE, LISTS);
        }

        @Test
        @DisplayName("types of DSL: list, and, or, optional, field, optionalField, named, recursive")
        void types() {
            assertAllTypes(TREE, LISTS);
        }
    }

    private static void assertAllCodecs(@NotNull final Object tree, @NotNull final Object lists) {
        final Codec<List<Folder>> children = Codecs.list(Folder.CODEC);

        assertRefused(LIST_CODEC.decode(OPS, lists));
        assertRefused(Codecs.optional(LIST_CODEC).decode(OPS, lists));
        assertRefused(LIST_CODEC.optionalOf().decode(OPS, lists));
        assertRefused(Codecs.either(LIST_CODEC, Codecs.list(Codecs.STRING)).decode(OPS, lists));
        assertRefused(LIST_CODEC.orElse(LIST_CODEC).decode(OPS, lists));
        // A refusal is final: a second codec that takes any value does not decode the data instead
        assertRefused(LIST_CODEC.orElse(anyValue()).decode(OPS, lists));
        assertRefused(LIST_CODEC.orElse(anyValue()).parse(OPS, lists));
        assertRefused(Codecs.either(LIST_CODEC, anyValue()).decode(OPS, lists));
        assertRefused(LIST_CODEC.xmap(l -> l, l -> l).decode(OPS, lists));
        assertRefused(LIST_CODEC.flatXmap(DataResult::success, DataResult::success).decode(OPS, lists));
        assertRefused(LIST_CODEC.withErrorContext("lists").decode(OPS, lists));
        assertRefused(Folder.CODEC.decode(OPS, tree));
        assertRefused(Folder.CODEC.listOf().decode(OPS, OPS.createList(java.util.stream.Stream.of(tree))));
        assertRefused(Codecs.pair(Codecs.STRING.fieldOf("name").codec(), children.fieldOf("children").codec())
                .decode(OPS, tree));
        assertRefused(children.fieldOf("children").codec().decode(OPS, tree));
        assertRefused(children.fieldOf("children").decode(OPS, tree));
        assertRefused(children.optionalFieldOf("children").codec().decode(OPS, tree));
        assertRefused(children.optionalFieldOf("children", List.of()).codec().decode(OPS, tree));
        assertRefused(children.optionalFieldOf("children").decode(OPS, tree));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void assertAllTypes(@NotNull final Object tree, @NotNull final Object lists) {
        final Type<?> listType = DSL.list(DSL.list(DSL.list(DSL.intType()))).apply(TypeFamily.empty());
        final Type<?> folder = DSL.recursive("Folder", self -> DSL.and(
                DSL.field("name", DSL.string()), DSL.field("children", DSL.list(self)))).apply(TypeFamily.empty());
        final Type<?> optionalChildren = DSL.and(DSL.optionalField("children", DSL.list(DSL.remainder())),
                DSL.remainder()).apply(TypeFamily.empty());
        final Type<?> optional = DSL.optional(DSL.field("children", DSL.list(DSL.remainder())))
                .apply(TypeFamily.empty());
        final Type<?> either = DSL.or(DSL.list(DSL.list(DSL.list(DSL.intType()))), DSL.list(DSL.string()))
                .apply(TypeFamily.empty());
        final Type<?> named = DSL.named("lists", DSL.list(DSL.list(DSL.list(DSL.intType()))))
                .apply(TypeFamily.empty());

        for (final Type<?> type : List.of(listType, either, named)) {
            assertRefused(type.codec().decode(OPS, lists));
            assertRefused(type.read(new Dynamic(OPS, lists)));
        }
        for (final Type<?> type : List.of(folder, optionalChildren, optional)) {
            assertRefused(type.codec().decode(OPS, tree));
            assertRefused(type.read(new Dynamic(OPS, tree)));
        }
    }

    /**
     * A codec that decodes any value to an empty list without reading it.
     */
    @NotNull
    private static Codec<List<List<List<Integer>>>> anyValue() {
        return Codec.of(
                new de.splatgames.aether.datafixers.api.codec.Encoder<>() {
                    @NotNull
                    @Override
                    public <T> DataResult<T> encode(@NotNull final List<List<List<Integer>>> input,
                                                    @NotNull final de.splatgames.aether.datafixers.api.dynamic
                                                            .DynamicOps<T> ops,
                                                    @NotNull final T prefix) {
                        return DataResult.success(prefix);
                    }
                },
                new de.splatgames.aether.datafixers.api.codec.Decoder<>() {
                    @NotNull
                    @Override
                    public <T> DataResult<de.splatgames.aether.datafixers.api.util.Pair<List<List<List<Integer>>>, T>>
                    decode(@NotNull final de.splatgames.aether.datafixers.api.dynamic.DynamicOps<T> ops,
                           @NotNull final T input) {
                        return DataResult.success(de.splatgames.aether.datafixers.api.util.Pair.of(List.of(), input));
                    }
                });
    }

    /**
     * Returns the outermost of {@code levels} lists, each of which holds the one before it twice.
     */
    @NotNull
    private static Object nestedLists(final int levels) {
        final StringBuilder text = new StringBuilder("a0: &a0 [1,1]\n");
        for (int i = 1; i <= levels; i++) {
            text.append('a').append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]\n");
        }
        return ((Map<?, ?>) new Yaml().load(text.toString())).get("a" + levels);
    }
}
