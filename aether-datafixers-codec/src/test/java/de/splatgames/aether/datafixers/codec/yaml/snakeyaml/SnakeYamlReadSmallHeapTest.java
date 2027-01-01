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
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Reads YAML whose aliases stand for far more places than its text has with codecs and types. The build runs this
 * class with a small heap, in which a read of every place would run out of memory.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Codecs and types reading SnakeYAML data with nested aliases in a small heap")
class SnakeYamlReadSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    private static final String REFUSAL =
            "Lists, maps or sets that occur more than once would make more than 10000000 values again";

    private static final int LEVELS = 24;

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    @Test
    @DisplayName("a codec for a tree that refers to itself returns an error before it builds anything")
    void codecOfATree() {
        final DataResult<Folder> result = Folder.CODEC.parse(SnakeYamlOps.INSTANCE, SnakeYamlOps.wrap(tree(LEVELS)));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message).contains(REFUSAL));
    }

    @Test
    @DisplayName("a recursive type returns an error before it builds anything")
    void recursiveType() {
        final Type<?> type = DSL.recursive("Folder", self -> DSL.and(
                DSL.field("name", DSL.string()), DSL.field("children", DSL.list(self)))).apply(TypeFamily.empty());

        final DataResult<?> result = type.read(new Dynamic<>(SnakeYamlOps.INSTANCE, SnakeYamlOps.wrap(tree(LEVELS))));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message).contains(REFUSAL));
    }

    @Test
    @DisplayName("a type declared level by level returns an error before it builds anything")
    void typeLevelByLevel() {
        TypeTemplate template = DSL.and(DSL.field("name", DSL.string()), DSL.field("children", DSL.list(DSL.string())));
        for (int i = 0; i < LEVELS; i++) {
            template = DSL.and(DSL.field("name", DSL.string()), DSL.field("children", DSL.list(template)));
        }

        final DataResult<?> result = template.apply(TypeFamily.empty())
                .read(new Dynamic<>(SnakeYamlOps.INSTANCE, SnakeYamlOps.wrap(tree(LEVELS))));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message).contains(REFUSAL));
    }

    @Test
    @DisplayName("data that was not passed through wrap is refused the same way")
    void withoutWrap() {
        final DataResult<Folder> result = Folder.CODEC.parse(SnakeYamlOps.INSTANCE, tree(LEVELS));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message).contains(REFUSAL));
    }

    /**
     * Loads a tree of folders in which each level names the level below twice through aliases.
     *
     * @param levels the levels below the root
     * @return the root folder as SnakeYAML loads it
     */
    @NotNull
    static Object tree(final int levels) {
        final StringBuilder text = new StringBuilder("l0: &l0 {name: leaf, children: []}\n");
        for (int i = 1; i <= levels; i++) {
            text.append('l').append(i).append(": &l").append(i).append(" {name: n, children: [*l").append(i - 1)
                    .append(", *l").append(i - 1).append("]}\n");
        }
        text.append("root: *l").append(levels).append('\n');
        return ((Map<?, ?>) new Yaml().load(text.toString())).get("root");
    }

    /**
     * A folder of a tree, read by a codec that refers to itself, as a codec for a tree is usually written.
     *
     * @param name     the name
     * @param children the folders inside
     */
    record Folder(@NotNull String name, @NotNull List<Folder> children) {

        static final Codec<Folder> CODEC = new Codec<>() {
            @Override
            @NotNull
            public <T> DataResult<T> encode(@NotNull final Folder input, @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                return Holder.RECORD.encode(input, ops, prefix);
            }

            @Override
            @NotNull
            public <T> DataResult<Pair<Folder, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
                return Holder.RECORD.decode(ops, input);
            }
        };

        /**
         * Holds the record codec, which refers to {@link #CODEC} for the children.
         */
        private static final class Holder {
            static final Codec<Folder> RECORD = RecordCodecBuilder.create(instance -> instance.group(
                    Codecs.STRING.fieldOf("name").forGetter(Folder::name),
                    Codecs.list(CODEC).fieldOf("children").forGetter(Folder::children)
            ).apply(instance, Folder::new));
        }
    }
}
