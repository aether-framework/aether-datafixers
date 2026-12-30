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
import de.splatgames.aether.datafixers.api.codec.Decoder;
import de.splatgames.aether.datafixers.api.codec.MapCodec;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that reading SnakeYAML data whose lists and maps occur in many places, as aliases make them, is refused
 * before the codecs read each place, with the limit of conversions into trees.
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@DisplayName("Decoding SnakeYAML data with shared lists and maps")
class SnakeYamlDecodeLimitTest {

    /**
     * The message for a parse of a tree of 22 levels, each naming the level below twice: 4,194,304 leaves. The parse
     * adds the name of the root, which its field codec counts first, and the list of its children.
     */
    private static final String TOO_MANY = "Lists and maps that occur more than once would make 25165820 values; "
            + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values";

    /**
     * The message for a direct decode of the children of the root alone, without parse.
     */
    private static final String TOO_MANY_CHILDREN = "Lists and maps that occur more than once would make 25165819 "
            + "values; the limit is 10000000, the larger of 10000000 and 4 times the distinct values";

    /**
     * A folder with a name and folders inside.
     */
    private record Folder(@NotNull String name, @NotNull List<Folder> children) {
    }

    /**
     * The codec of a folder, built as the codec of a tree is usually built: with a reference to itself.
     */
    private static final Codec<Folder> FOLDER = new Codec<>() {
        @NotNull
        @Override
        public <T> DataResult<T> encode(@NotNull final Folder input, @NotNull final DynamicOps<T> ops,
                                        @NotNull final T prefix) {
            return Holder.CODEC.encode(input, ops, prefix);
        }

        @NotNull
        @Override
        public <T> DataResult<Pair<Folder, T>> decode(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
            return Holder.CODEC.decode(ops, input);
        }
    };

    /**
     * Holds the record codec, which refers to {@link #FOLDER}.
     */
    private static final class Holder {
        static final Codec<Folder> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codecs.STRING.fieldOf("name").forGetter(Folder::name),
                Codecs.list(FOLDER).fieldOf("children").forGetter(Folder::children)
        ).apply(instance, Folder::new));
    }

    /**
     * Loads a document of the given number of levels, each naming the level below twice through aliases, and
     * returns its root as {@link SnakeYamlOps#wrap(Object)} returns it.
     */
    @NotNull
    private static Object folders(final int levels) {
        final StringBuilder yaml = new StringBuilder("l0: &l0 {name: leaf, children: []}\n");
        for (int i = 1; i <= levels; i++) {
            yaml.append("l").append(i).append(": &l").append(i).append(" {name: n, children: [*l").append(i - 1)
                    .append(", *l").append(i - 1).append("]}\n");
        }
        yaml.append("root: *l").append(levels).append('\n');
        final Map<?, ?> loaded = new Yaml().load(yaml.toString());
        return SnakeYamlOps.wrap(loaded.get("root"));
    }

    /**
     * Loads a document of the given number of levels, as {@link #folders(int)} does, and returns the given root, which
     * names the levels by their aliases, as SnakeYAML loads it, without {@link SnakeYamlOps#wrap(Object)}.
     */
    @NotNull
    private static Object loaded(final int levels, @NotNull final String root) {
        return loaded(levels, root, "");
    }

    /**
     * Loads a document as {@link #loaded(int, String)} does, with further lines between the levels and the root.
     */
    @NotNull
    private static Object loaded(final int levels, @NotNull final String root, @NotNull final String between) {
        final StringBuilder yaml = new StringBuilder("l0: &l0 {name: leaf, children: []}\n");
        for (int i = 1; i <= levels; i++) {
            yaml.append("l").append(i).append(": &l").append(i).append(" {name: n, children: [*l").append(i - 1)
                    .append(", *l").append(i - 1).append("]}\n");
        }
        yaml.append(between).append("root: ").append(root).append('\n');
        final Map<?, ?> loaded = new Yaml().load(yaml.toString());
        return loaded.get("root");
    }

    /**
     * Returns the type of the folder tree declared without recursion, {@code levels + 1} levels deep.
     */
    @NotNull
    private static Type<?> folderType(final int levels) {
        TypeTemplate template = DSL.and(DSL.field("name", DSL.string()), DSL.field("children", DSL.list(DSL.string())));
        for (int i = 0; i < levels; i++) {
            template = DSL.and(DSL.field("name", DSL.string()), DSL.field("children", DSL.list(template)));
        }
        return template.apply(TypeFamily.empty());
    }

    @Test
    @DisplayName("Codec.parse refuses a tree whose places exceed the limit, with the message of the limit")
    void parseRefuses() {
        final DataResult<Folder> result = FOLDER.parse(SnakeYamlOps.INSTANCE, folders(22));

        assertThat(result.error()).contains(TOO_MANY);
    }

    @Test
    @DisplayName("a parse refuses fields that each stay within the limit when their sum exceeds it")
    void fieldsAddUp() {
        // Each field names the same tree of 6,291,453 values at all places, within the limit alone
        final Object doc = loaded(20, "{a: *l20, b: *l20}");
        final Codec<Pair<Folder, Folder>> two = RecordCodecBuilder.create(instance -> instance.group(
                FOLDER.fieldOf("a").forGetter(Pair::first),
                FOLDER.fieldOf("b").forGetter(Pair::second)
        ).apply(instance, Pair::of));

        final DataResult<Pair<Folder, Folder>> result = two.parse(SnakeYamlOps.INSTANCE, doc);

        assertThat(result.error()).contains("Lists and maps that occur more than once would make 12582906 values; "
                + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
    }

    @Test
    @DisplayName("a parse refuses many fields that each stay far below the limit when their sum exceeds it")
    void manySmallFieldsAddUp() {
        // 14 fields, each naming the same tree of 786,429 values at all places, which no field reaches the limit
        // with: 11,010,006 values together (SnakeYAML loads at most 50 aliases of lists and maps)
        final StringJoiner root = new StringJoiner(", ", "{", "}");
        for (int i = 0; i < 14; i++) {
            root.add("f" + i + ": *l17");
        }
        final Object doc = loaded(17, root.toString());
        final Decoder<List<Folder>> fields = new Decoder<>() {
            @NotNull
            @Override
            public <T> DataResult<Pair<List<Folder>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                               @NotNull final T input) {
                final List<Folder> read = new ArrayList<>();
                for (int i = 0; i < 14; i++) {
                    final DataResult<Folder> field = FOLDER.fieldOf("f" + i).decode(ops, input);
                    if (field.isError()) {
                        return DataResult.error(field.error().orElseThrow());
                    }
                    read.add(field.result().orElseThrow());
                }
                return DataResult.success(Pair.of(read, input));
            }
        };

        final DataResult<List<Folder>> parsed = fields.parse(SnakeYamlOps.INSTANCE, doc);
        final DataResult<Folder> one = FOLDER.fieldOf("f0").codec().parse(SnakeYamlOps.INSTANCE, doc);

        // The 13th field brings the sum over the limit: 13 * 786,429 values
        assertThat(parsed.error()).contains("Lists and maps that occur more than once would make 10223577 values; "
                + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
        assertThat(one.isSuccess()).isTrue();
    }

    @Test
    @DisplayName("a direct decode of nested records adds up their fields as a parse does")
    void directDecodeAddsUp() {
        // Three fields name one map whose six fields name one tree of 786,429 values: 14,155,725 values together,
        // while each field of the outer record stays within the limit
        final StringJoiner inner = new StringJoiner(", ", "x: &x {", "}\n");
        for (int i = 0; i < 6; i++) {
            inner.add("f" + i + ": *l17");
        }
        final Object doc = loaded(17, "{a: *x, b: *x, c: *x}", inner.toString());
        final Codec<List<Folder>> six = RecordCodecBuilder.create(instance -> instance.group(
                FOLDER.fieldOf("f0").forGetter(l -> l.get(0)), FOLDER.fieldOf("f1").forGetter(l -> l.get(1)),
                FOLDER.fieldOf("f2").forGetter(l -> l.get(2)), FOLDER.fieldOf("f3").forGetter(l -> l.get(3)),
                FOLDER.fieldOf("f4").forGetter(l -> l.get(4)), FOLDER.fieldOf("f5").forGetter(l -> l.get(5))
        ).apply(instance, List::of));
        final Codec<List<List<Folder>>> three = RecordCodecBuilder.create(instance -> instance.group(
                six.fieldOf("a").forGetter(l -> l.get(0)), six.fieldOf("b").forGetter(l -> l.get(1)),
                six.fieldOf("c").forGetter(l -> l.get(2))
        ).apply(instance, List::of));

        final DataResult<Pair<List<List<Folder>>, Object>> decoded = three.decode(SnakeYamlOps.INSTANCE, doc);
        // A pair reads the same tree of 6,291,453 values twice
        final DataResult<Pair<Pair<Folder, Folder>, Object>> pair = Codecs.pair(FOLDER, FOLDER)
                .decode(SnakeYamlOps.INSTANCE, loaded(20, "*l20"));
        final DataResult<Pair<Pair<Folder, Folder>, Object>> smallPair = Codecs.pair(FOLDER, FOLDER)
                .decode(SnakeYamlOps.INSTANCE, loaded(17, "*l17"));

        assertThat(decoded.error()).contains("Lists and maps that occur more than once would make 14155725 values; "
                + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
        assertThat(pair.error().orElseThrow()).startsWith("Lists and maps that occur more than once would make ");
        assertThat(smallPair.isSuccess()).isTrue();
    }

    @Test
    @DisplayName("a direct decode of the map codec of a record adds up the counts of its fields")
    void directMapCodecDecodeAddsUp() {
        // As in directDecodeAddsUp, but through the MapCodec of RecordCodecBuilder.mapCodec, without Codec.decode
        final StringJoiner inner = new StringJoiner(", ", "x: &x {", "}\n");
        for (int i = 0; i < 6; i++) {
            inner.add("f" + i + ": *l17");
        }
        final Object doc = loaded(17, "{a: *x, b: *x, c: *x}", inner.toString());
        final Codec<List<Folder>> six = RecordCodecBuilder.create(instance -> instance.group(
                FOLDER.fieldOf("f0").forGetter(l -> l.get(0)), FOLDER.fieldOf("f1").forGetter(l -> l.get(1)),
                FOLDER.fieldOf("f2").forGetter(l -> l.get(2)), FOLDER.fieldOf("f3").forGetter(l -> l.get(3)),
                FOLDER.fieldOf("f4").forGetter(l -> l.get(4)), FOLDER.fieldOf("f5").forGetter(l -> l.get(5))
        ).apply(instance, List::of));
        final MapCodec<List<List<Folder>>> three = RecordCodecBuilder.mapCodec(instance -> instance.group(
                six.fieldOf("a").forGetter(l -> l.get(0)), six.fieldOf("b").forGetter(l -> l.get(1)),
                six.fieldOf("c").forGetter(l -> l.get(2))
        ).apply(instance, List::of));

        final DataResult<List<List<Folder>>> decoded = three.decode(SnakeYamlOps.INSTANCE, doc);

        assertThat(decoded.error()).contains("Lists and maps that occur more than once would make 14155725 values; "
                + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
    }

    @Test
    @DisplayName("a parse adds a list of records and a later field, and does not count the fields inside the list")
    void listOfRecordsAndFieldAddUp() {
        final Object doc = loaded(20, "{items: [{t: *l20}], extra: *l20}");
        final Codec<Folder> itemCodec = RecordCodecBuilder.create(instance -> instance.group(
                FOLDER.fieldOf("t").forGetter(folder -> folder)
        ).apply(instance, folder -> folder));
        final Codec<Pair<List<Folder>, Folder>> outer = RecordCodecBuilder.create(instance -> instance.group(
                Codecs.list(itemCodec).fieldOf("items").forGetter(Pair::first),
                FOLDER.fieldOf("extra").forGetter(Pair::second)
        ).apply(instance, Pair::of));

        final DataResult<Pair<List<Folder>, Folder>> refused = outer.parse(SnakeYamlOps.INSTANCE, doc);
        final DataResult<List<Folder>> items = Codecs.list(itemCodec).fieldOf("items").codec()
                .parse(SnakeYamlOps.INSTANCE, doc);

        assertThat(refused.error()).contains("Lists and maps that occur more than once would make 12582908 values; "
                + "the limit is 10000000, the larger of 10000000 and 4 times the distinct values");
        assertThat(items.result().orElseThrow()).hasSize(1);
    }

    @Test
    @DisplayName("Codec.decode of a record codec refuses it at its first field")
    void decodeRefuses() {
        final DataResult<Pair<Folder, Object>> result = FOLDER.decode(SnakeYamlOps.INSTANCE, folders(22));

        assertThat(result.isError()).isTrue();
        assertThat(result.error().orElseThrow()).contains("Lists and maps that occur more than once would make");
    }

    @Test
    @DisplayName("Type.read refuses it")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void typeReadRefuses() {
        final DataResult<?> result = folderType(22).read(new Dynamic(SnakeYamlOps.INSTANCE, folders(22)));

        assertThat(result.error()).contains(TOO_MANY);
    }

    @Test
    @DisplayName("data loaded by SnakeYAML without wrap is refused as well")
    void unwrappedRefused() {
        final StringBuilder yaml = new StringBuilder("l0: &l0 [leaf]\n");
        for (int i = 1; i <= 22; i++) {
            yaml.append("l").append(i).append(": &l").append(i).append(" [*l").append(i - 1).append(", *l")
                    .append(i - 1).append("]\n");
        }
        final Map<?, ?> loaded = new Yaml().load(yaml.toString());

        final DataResult<?> result = Codecs.list(Codecs.list(Codecs.list(Codecs.STRING)))
                .parse(SnakeYamlOps.INSTANCE, loaded.get("l22"));

        assertThat(result.isError()).isTrue();
        assertThat(result.error().orElseThrow()).startsWith("Lists and maps that occur more than once would make");
    }

    @Test
    @DisplayName("a document with a few aliases decodes as before")
    void fewAliasesDecode() {
        final DataResult<Folder> result = FOLDER.parse(SnakeYamlOps.INSTANCE, folders(4));

        final Folder root = result.result().orElseThrow();
        assertThat(root.name()).isEqualTo("n");
        assertThat(countLeaves(root)).isEqualTo(16);
    }

    @Test
    @DisplayName("a list that contains itself is refused instead of overflowing the stack")
    void containsItself() {
        final List<Object> list = new ArrayList<>();
        list.add(list);

        final DataResult<?> result = Codecs.list(Codecs.STRING).parse(SnakeYamlOps.INSTANCE, list);

        assertThat(result.error()).contains("A list or map contains itself");
    }

    @Test
    @DisplayName("the field codec of a record refuses it by a direct decode, without parse")
    void fieldDecodeRefuses() {
        final DataResult<List<Folder>> result = Codecs.list(FOLDER).fieldOf("children")
                .decode(SnakeYamlOps.INSTANCE, folders(22));

        assertThat(result.error()).contains(TOO_MANY_CHILDREN);
    }

    @Test
    @DisplayName("a read after a refusal on the same thread reads as before")
    void readAfterRefusal() {
        final DataResult<Folder> refused = FOLDER.parse(SnakeYamlOps.INSTANCE, folders(22));
        final DataResult<Folder> read = FOLDER.parse(SnakeYamlOps.INSTANCE, folders(4));

        assertThat(refused.isError()).isTrue();
        assertThat(countLeaves(read.result().orElseThrow())).isEqualTo(16);
    }

    /**
     * Counts the folders without children, without calling itself.
     */
    private static int countLeaves(@NotNull final Folder root) {
        final List<Folder> open = new ArrayList<>(List.of(root));
        int leaves = 0;
        while (!open.isEmpty()) {
            final Folder folder = open.remove(open.size() - 1);
            if (folder.children().isEmpty()) {
                leaves++;
            }
            open.addAll(folder.children());
        }
        return leaves;
    }
}
