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

package de.splatgames.aether.datafixers.testkit;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Bool;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Int;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Items;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Node;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Obj;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Str;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.stream.LongStream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Builds generated trees with {@link TestData} in all six formats and compares them with the same trees built
 * directly with the operations of the format; checks that each factory uses the format it names.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TestData builds generated trees in all six formats")
class TestDataPropertyTest {

    @NotNull
    static LongStream seeds() {
        return Tree.seeds(150);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the builder gives the same data as the operations of the format")
    void builderEqualsOps(final long seed) {
        final Obj tree = new Tree.Gen(seed).object();
        Tree.FORMATS.forEach((format, ops) -> assertThatCode(() -> compare(ops, tree))
                .as("seed %d, %s: %s", seed, format, tree.text()).doesNotThrowAnyException());
    }

    private static <T> void compare(@NotNull final DynamicOps<T> ops, @NotNull final Obj tree) {
        final TestDataBuilder<T> builder = TestData.using(ops).object();
        fill(builder, tree);
        final Dynamic<T> built = builder.build();

        assertThat(built).isEqualTo(Tree.dynamic(ops, tree));
        org.assertj.core.api.Assertions.assertThat(built.ops()).isSameAs(ops);
    }

    private static <T> void fill(@NotNull final TestDataBuilder<T> builder, @NotNull final Obj obj) {
        obj.fields().forEach((key, value) -> {
            if (value instanceof Str str) {
                builder.put(key, str.value());
            } else if (value instanceof Int number) {
                builder.put(key, number.value());
            } else if (value instanceof Bool bool) {
                builder.put(key, bool.value());
            } else if (value instanceof Items items) {
                builder.putList(key, list -> items.items().forEach(item -> add(list, item)));
            } else {
                builder.putObject(key, nested -> fill(nested, (Obj) value));
            }
        });
    }

    private static <T> void add(@NotNull final TestDataListBuilder<T> list, @NotNull final Node item) {
        if (item instanceof Str str) {
            list.add(str.value());
        } else if (item instanceof Int number) {
            list.add(number.value());
        } else {
            list.add(((Bool) item).value());
        }
    }

    @Test
    @DisplayName("each factory builds in the format it names")
    void factoriesUseTheirFormat() {
        final Map<DynamicOps<?>, DynamicOps<?>> pairs = Map.of(
                TestData.gson().object().build().ops(), GsonOps.INSTANCE,
                TestData.jacksonJson().object().build().ops(), JacksonJsonOps.INSTANCE,
                TestData.jacksonYaml().object().build().ops(), JacksonYamlOps.INSTANCE,
                TestData.snakeYaml().object().build().ops(), SnakeYamlOps.INSTANCE,
                TestData.jacksonToml().object().build().ops(), JacksonTomlOps.INSTANCE,
                TestData.jacksonXml().object().build().ops(), JacksonXmlOps.INSTANCE);

        pairs.forEach((actual, expected) -> org.assertj.core.api.Assertions.assertThat(actual).isSameAs(expected));
    }

    @Test
    @DisplayName("a later put of the same key replaces the earlier value, and fields need object()")
    void laterPutReplaces() {
        assertThat(TestData.gson().object().put("a", 1).put("a", "two").build())
                .hasOnlyFields("a").hasStringField("a", "two");
        assertThatThrownBy(() -> TestData.gson().put("a", 1)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Call object() before adding fields");
        assertThatThrownBy(() -> TestData.gson().build()).isInstanceOf(IllegalStateException.class)
                .hasMessage("Call object() before building. Use string(), integer(), etc. for direct primitive "
                        + "creation.");
    }
}
