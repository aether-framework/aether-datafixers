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

import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlReadSmallHeapTest.Folder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reads SnakeYAML data with aliases through codecs and types, within and beyond the limits of
 * {@link SnakeYamlOps#MAX_REPEATED_VALUES} and {@link SnakeYamlOps#MAX_REPEAT_FACTOR}.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Codecs and types reading SnakeYAML data with aliases")
class SnakeYamlReadLimitsTest {

    private static final String REFUSAL =
            "Lists, maps or sets that occur more than once would make more than 10000000 values again";

    @Test
    @DisplayName("a document that names a default list in several places is read in full at each place")
    void defaultsThroughAliases() {
        final Object data = SnakeYamlOps.wrap(new Yaml().load("""
                name: root
                children:
                  - &empty {name: a, children: []}
                  - {name: b, children: [*empty, *empty]}
                  - *empty
                """));

        final DataResult<Folder> result = Folder.CODEC.parse(SnakeYamlOps.INSTANCE, data);

        assertThat(result.result()).hasValue(new Folder("root", List.of(
                new Folder("a", List.of()),
                new Folder("b", List.of(new Folder("a", List.of()), new Folder("a", List.of()))),
                new Folder("a", List.of()))));
    }

    @Test
    @DisplayName("20 levels of aliases, about 6.3 million values at all places, are read in full")
    void withinTheLimit() {
        final DataResult<Folder> result = Folder.CODEC.parse(SnakeYamlOps.INSTANCE,
                SnakeYamlOps.wrap(SnakeYamlReadSmallHeapTest.tree(20)));

        assertThat(result.result()).hasValueSatisfying(root -> assertThat(leaves(root)).isEqualTo(1L << 20));
    }

    @Test
    @DisplayName("21 levels of aliases, about 12.6 million values at all places, are refused with an error result")
    void beyondTheLimit() {
        final DataResult<Folder> result = Folder.CODEC.parse(SnakeYamlOps.INSTANCE,
                SnakeYamlOps.wrap(SnakeYamlReadSmallHeapTest.tree(21)));

        assertThat(result.error()).hasValue(REFUSAL);
    }

    @Test
    @DisplayName("a direct decode of the record, without parse, is refused at its fields")
    void beyondTheLimitByDecode() {
        final DataResult<?> result = Folder.CODEC.decode(SnakeYamlOps.INSTANCE,
                SnakeYamlOps.wrap(SnakeYamlReadSmallHeapTest.tree(21)));

        // Both fields of the record read the refused map
        assertThat(result.error()).hasValue(REFUSAL + "; " + REFUSAL);
    }

    @Test
    @DisplayName("a list that contains itself is refused with the message of a conversion")
    void listContainsItself() {
        final List<Object> list = new ArrayList<>();
        list.add(list);

        final DataResult<?> result = Codecs.list(Codecs.STRING).parse(SnakeYamlOps.INSTANCE, list);

        assertThat(result.error()).hasValue("A list, map or set contains itself");
    }

    @Test
    @DisplayName("a folder that contains itself is refused by the codec and by the type")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void folderContainsItself() {
        final List<Object> children = new ArrayList<>();
        final Map<String, Object> folder = new LinkedHashMap<>();
        folder.put("name", "loop");
        folder.put("children", children);
        children.add(folder);

        final DataResult<Folder> codec = Folder.CODEC.parse(SnakeYamlOps.INSTANCE, folder);
        final Type<?> type = DSL.recursive("Folder", self -> DSL.and(
                DSL.field("name", DSL.string()), DSL.field("children", DSL.list(self)))).apply(TypeFamily.empty());
        final DataResult<?> typed = type.read(new Dynamic(SnakeYamlOps.INSTANCE, folder));

        assertThat(codec.error()).hasValue("A list, map or set contains itself");
        assertThat(typed.error()).hasValue("A list, map or set contains itself");
    }

    @Test
    @DisplayName("lists nested as deep as a conversion follows are counted, one level more is refused")
    void depthLimit() {
        final Object deepest = nested(SnakeYamlOps.MAX_DEPTH);
        final Object tooDeep = nested(SnakeYamlOps.MAX_DEPTH + 1);

        assertThat(SnakeYamlOps.INSTANCE.refuseRead(deepest)).isNull();
        assertThat(SnakeYamlOps.INSTANCE.refuseRead(tooDeep))
                .isEqualTo("Lists and maps are nested deeper than 1000 levels");
    }

    @Test
    @DisplayName("folders nested deeper than a conversion follows are refused before the codec reads them")
    void deepFoldersRefused() {
        Object folder = Map.of("name", "leaf", "children", List.of());
        for (int i = 0; i < 600; i++) {
            folder = Map.of("name", "n", "children", List.of(folder));
        }

        final DataResult<Folder> result = Folder.CODEC.parse(SnakeYamlOps.INSTANCE, folder);

        assertThat(result.error()).hasValue("Lists and maps are nested deeper than 1000 levels");
    }

    @Test
    @DisplayName("a list codec is refused at the outermost list, and a read after the refusal works")
    void listCodecThenNextRead() {
        final Object data = SnakeYamlOps.wrap(new Yaml().load(nestedLists(24)));
        final Object list = ((Map<?, ?>) data).get("a24");

        final DataResult<?> refused = Codecs.list(Codecs.list(Codecs.list(Codecs.INT))).parse(
                SnakeYamlOps.INSTANCE, list);
        final DataResult<List<Integer>> next = Codecs.list(Codecs.INT).parse(SnakeYamlOps.INSTANCE,
                ((Map<?, ?>) data).get("a0"));

        assertThat(refused.error()).hasValue(REFUSAL);
        assertThat(next.result()).hasValue(List.of(1, 1));
    }

    @Test
    @DisplayName("an optional field and the passthrough of a type read the same data like before")
    void optionalFieldAndPassthrough() {
        final Object data = SnakeYamlOps.wrap(new Yaml().load("a: &x [1, 2]\nb: *x\n"));
        final Type<?> type = DSL.and(DSL.optional(DSL.field("a", DSL.list(DSL.intType()))),
                DSL.remainder()).apply(TypeFamily.empty());

        final DataResult<Optional<List<Integer>>> optional = Codecs.list(Codecs.INT).optionalFieldOf("b")
                .codec().parse(SnakeYamlOps.INSTANCE, data);
        final DataResult<?> typed = type.read(new Dynamic<>(SnakeYamlOps.INSTANCE, data));

        assertThat(optional.result()).hasValue(Optional.of(List.of(1, 2)));
        assertThat(typed.isSuccess()).isTrue();
    }

    /**
     * Returns the given number of lists, each inside the next, with a number in the innermost.
     */
    @NotNull
    private static Object nested(final int levels) {
        Object value = 1;
        for (int i = 0; i < levels; i++) {
            final List<Object> list = new ArrayList<>();
            list.add(value);
            value = list;
        }
        return value;
    }

    @NotNull
    private static String nestedLists(final int levels) {
        final StringBuilder text = new StringBuilder("a0: &a0 [1,1]\n");
        for (int i = 1; i <= levels; i++) {
            text.append('a').append(i).append(": &a").append(i)
                    .append(" [*a").append(i - 1).append(",*a").append(i - 1).append("]\n");
        }
        return text.toString();
    }

    private static long leaves(@NotNull final Folder root) {
        // An explicit stack: the tree has a million leaves
        final java.util.ArrayDeque<Folder> open = new java.util.ArrayDeque<>();
        open.push(root);
        long leaves = 0;
        while (!open.isEmpty()) {
            final Folder folder = open.pop();
            if (folder.children().isEmpty()) {
                leaves++;
            }
            folder.children().forEach(open::push);
        }
        return leaves;
    }
}
