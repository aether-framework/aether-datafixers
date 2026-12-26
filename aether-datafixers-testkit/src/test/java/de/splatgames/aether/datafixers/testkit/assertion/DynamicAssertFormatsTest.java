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

package de.splatgames.aether.datafixers.testkit.assertion;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Bool;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Int;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Items;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Node;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Obj;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Str;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the documented contract of {@link DynamicAssert} in all six formats: on generated trees every check passes
 * and fails exactly as the testkit documentation says, with the same message in every format.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DynamicAssert in all six formats")
class DynamicAssertFormatsTest {

    @NotNull
    static LongStream seeds() {
        return Tree.seeds(150);
    }

    @NotNull
    static Stream<String> formats() {
        return Tree.formatNames();
    }

    @NotNull
    private static String context(final long seed, @NotNull final String format, @NotNull final Node tree) {
        return "seed " + seed + ", " + format + ": " + tree.text();
    }

    @Nested
    @DisplayName("on generated trees")
    class Generated {

        @ParameterizedTest(name = "seed {0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertFormatsTest#seeds")
        @DisplayName("isEqualTo passes for the same data in any order of fields")
        void equalInAnyOrder(final long seed) {
            final Tree.Gen gen = new Tree.Gen(seed);
            final Obj tree = gen.object();
            final Node shuffled = gen.shuffled(tree);
            Tree.FORMATS.forEach((format, ops) -> assertThatCode(() -> equal(ops, tree, shuffled))
                    .as(context(seed, format, tree)).doesNotThrowAnyException());
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertFormatsTest#seeds")
        @DisplayName("isEqualTo fails if one value differs, and shows both values")
        void notEqualIfOneValueDiffers(final long seed) {
            final Tree.Gen gen = new Tree.Gen(seed);
            final Obj tree = gen.object();
            final Obj changed = new Obj(withField(tree, "added", new Str("x")));
            Tree.FORMATS.forEach((format, ops) -> assertThatThrownBy(() -> equal(ops, tree, changed))
                    .as(context(seed, format, tree))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageStartingWith(String.format("Expected to be equal to:%n  ")));
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertFormatsTest#seeds")
        @DisplayName("hasOnlyFields passes for exactly the fields in any order, and names the first difference")
        void hasOnlyFieldsMatchesExactly(final long seed) {
            final Tree.Gen gen = new Tree.Gen(seed);
            final Obj tree = gen.object();
            final List<String> keys = new ArrayList<>(((Obj) gen.shuffled(tree)).fields().keySet());
            Tree.FORMATS.forEach((format, ops) -> {
                final String message = context(seed, format, tree);
                assertThatCode(() -> assertThat(Tree.dynamic(ops, tree)).hasOnlyFields(keys.toArray(String[]::new)))
                        .as(message).doesNotThrowAnyException();
                final List<String> more = new ArrayList<>(keys);
                more.add("missing");
                assertThatThrownBy(() -> assertThat(Tree.dynamic(ops, tree)).hasOnlyFields(more.toArray(String[]::new)))
                        .as(message).isInstanceOf(AssertionError.class)
                        .hasMessageContaining("Expected to have field 'missing' but it was not found. Available fields: "
                                + new ArrayList<>(tree.fields().keySet()));
                if (!keys.isEmpty()) {
                    final List<String> fewer = keys.subList(1, keys.size());
                    assertThatThrownBy(() -> assertThat(Tree.dynamic(ops, tree))
                            .hasOnlyFields(fewer.toArray(String[]::new)))
                            .as(message).isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected to have only fields " + fewer
                                    + " but found unexpected field '" + keys.get(0) + "'");
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertFormatsTest#seeds")
        @DisplayName("a typed field check passes for a value of its type and never converts another type")
        void typedChecksDoNotConvert(final long seed) {
            final Obj tree = new Tree.Gen(seed).object();
            Tree.FORMATS.forEach((format, ops) -> tree.fields().forEach((key, value) -> {
                final String message = context(seed, format, tree) + ", field " + key;
                final DynamicAssert<?> check = assertThat(Tree.dynamic(ops, tree));
                assertThatCode(() -> check.hasField(key)).as(message).doesNotThrowAnyException();
                assertThatThrownBy(() -> check.doesNotHaveField(key)).as(message).isInstanceOf(AssertionError.class)
                        .hasMessageContaining("Expected to NOT have field '" + key + "' but it was found with value: ");
                if (value instanceof Str str) {
                    assertThatCode(() -> check.hasStringField(key, str.value())).as(message)
                            .doesNotThrowAnyException();
                    assertThatThrownBy(() -> check.hasIntField(key, 0)).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected field '" + key + "' to be 0 but was null");
                    assertThatThrownBy(() -> check.hasBooleanField(key, true)).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected field '" + key + "' to be true but was null");
                    assertThatCode(() -> check.field(key).isString()).as(message).doesNotThrowAnyException();
                } else if (value instanceof Int number) {
                    assertThatCode(() -> check.hasIntField(key, number.value())
                            .hasLongField(key, number.value())
                            .hasDoubleField(key, number.value(), 0.0)).as(message).doesNotThrowAnyException();
                    assertThatThrownBy(() -> check.hasStringField(key, Integer.toString(number.value())))
                            .as(message).isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected field '" + key + "' to be '" + number.value()
                                    + "' but was 'null'");
                    assertThatThrownBy(() -> check.hasIntField(key, number.value() ^ 1)).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("to be " + (number.value() ^ 1) + " but was " + number.value());
                    assertThatCode(() -> check.field(key).isNumber()).as(message).doesNotThrowAnyException();
                } else if (value instanceof Bool bool) {
                    assertThatCode(() -> check.hasBooleanField(key, bool.value())).as(message)
                            .doesNotThrowAnyException();
                    assertThatThrownBy(() -> check.hasIntField(key, bool.value() ? 1 : 0)).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("but was null");
                    assertThatThrownBy(() -> check.hasStringField(key, Boolean.toString(bool.value())))
                            .as(message).isInstanceOf(AssertionError.class)
                            .hasMessageContaining("but was 'null'");
                    assertThatCode(() -> check.field(key).isBoolean()).as(message).doesNotThrowAnyException();
                } else if (value instanceof Items items) {
                    assertThatCode(() -> check.field(key).isList().hasSize(items.items().size()))
                            .as(message).doesNotThrowAnyException();
                    assertThatThrownBy(() -> check.field(key).isMap()).as(message).isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected at '" + key + "' to be a map but was: list");
                } else {
                    assertThatCode(() -> check.field(key).isMap()).as(message).doesNotThrowAnyException();
                    assertThatThrownBy(() -> check.field(key).hasSize(0)).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected at '" + key + "' to be a list but was: map");
                }
            }));
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertFormatsTest#seeds")
        @DisplayName("atPath reaches the same value as a chain of field calls")
        void atPathEqualsFieldChain(final long seed) {
            final Obj tree = new Tree.Gen(seed).object();
            final List<List<String>> paths = new ArrayList<>();
            collectPaths(tree, new ArrayList<>(), paths);
            Tree.FORMATS.forEach((format, ops) -> {
                for (final List<String> path : paths) {
                    assertThatCode(() -> samePlace(ops, tree, path))
                            .as(context(seed, format, tree) + ", path " + path).doesNotThrowAnyException();
                }
            });
        }

        @ParameterizedTest(name = "seed {0}")
        @MethodSource("de.splatgames.aether.datafixers.testkit.assertion.DynamicAssertFormatsTest#seeds")
        @DisplayName("a list check passes for the values of the list in any order, and fails for another value")
        void listChecks(final long seed) {
            final Tree.Gen gen = new Tree.Gen(seed);
            final List<Node> items = new ArrayList<>();
            final boolean texts = gen.random().nextBoolean();
            final int count = gen.random().nextInt(5);
            for (int index = 0; index < count; index++) {
                items.add(texts ? new Str("v" + gen.random().nextInt(10)) : new Int(gen.random().nextInt(-5, 5)));
            }
            final Obj tree = new Obj(Map.of("list", new Items(items)));
            final List<Node> reversed = new ArrayList<>(items);
            java.util.Collections.reverse(reversed);
            Tree.FORMATS.forEach((format, ops) -> {
                final String message = context(seed, format, tree);
                final DynamicAssert<?> list = assertThat(Tree.dynamic(ops, tree)).field("list");
                if (texts) {
                    assertThatCode(() -> list.containsStringValues(reversed.stream()
                            .map(node -> ((Str) node).value()).toArray(String[]::new)))
                            .as(message).doesNotThrowAnyException();
                    assertThatThrownBy(() -> list.containsStringValues("other")).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected at 'list' to contain 'other' but values were: ");
                } else {
                    assertThatCode(() -> list.containsIntValues(reversed.stream()
                            .mapToInt(node -> ((Int) node).value()).toArray()))
                            .as(message).doesNotThrowAnyException();
                    assertThatThrownBy(() -> list.containsIntValues(99)).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected at 'list' to contain 99 but values were: ");
                }
                if (items.isEmpty()) {
                    assertThatCode(list::isEmpty).as(message).doesNotThrowAnyException();
                    assertThatThrownBy(list::isNotEmpty).as(message).isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected at 'list' to not be empty");
                } else {
                    assertThatCode(list::isNotEmpty).as(message).doesNotThrowAnyException();
                    assertThatThrownBy(list::isEmpty).as(message).isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Expected at 'list' to have size 0 but was " + items.size());
                    assertThatThrownBy(() -> list.atIndex(items.size())).as(message)
                            .isInstanceOf(AssertionError.class)
                            .hasMessageContaining("Index " + items.size() + " out of bounds for list at 'list' with size "
                                    + items.size());
                }
            });
        }
    }

    private static <T> void equal(@NotNull final DynamicOps<T> ops, @NotNull final Node actual,
                                  @NotNull final Node expected) {
        assertThat(Tree.dynamic(ops, actual)).isEqualTo(Tree.dynamic(ops, expected));
    }

    private static <T> void samePlace(@NotNull final DynamicOps<T> ops, @NotNull final Node tree,
                                      @NotNull final List<String> path) {
        DynamicAssert<T> chain = assertThat(Tree.dynamic(ops, tree));
        Node node = tree;
        for (final String key : path) {
            chain = chain.field(key);
            node = Objects.requireNonNull(((Obj) node).fields().get(key), key);
        }
        final Dynamic<T> expected = Tree.dynamic(ops, node);
        chain.isEqualTo(expected);
        assertThat(Tree.dynamic(ops, tree)).atPath(String.join(".", path)).isEqualTo(expected);
    }

    private static void collectPaths(@NotNull final Obj obj, @NotNull final List<String> prefix,
                                     @NotNull final List<List<String>> out) {
        obj.fields().forEach((key, value) -> {
            final List<String> path = new ArrayList<>(prefix);
            path.add(key);
            out.add(path);
            if (value instanceof Obj nested) {
                collectPaths(nested, path, out);
            }
        });
    }

    @NotNull
    private static Map<String, Node> withField(@NotNull final Obj obj, @NotNull final String key,
                                               @NotNull final Node value) {
        final Map<String, Node> fields = new LinkedHashMap<>(obj.fields());
        fields.put(key, value);
        return fields;
    }
}
