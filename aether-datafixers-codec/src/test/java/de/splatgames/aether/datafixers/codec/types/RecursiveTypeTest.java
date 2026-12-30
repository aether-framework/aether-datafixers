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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Recursive types")
class RecursiveTypeTest {

    private static final TypeTemplate NODE = DSL.recursive("node", self ->
            DSL.and(DSL.field("value", DSL.string()), DSL.optionalField("next", self)));

    /**
     * A recursive type with several combinators per level, each of which needs frames of the stack.
     */
    private static final TypeTemplate HEAVY = DSL.recursive("heavy", self -> DSL.and(
            DSL.field("v", DSL.string()),
            DSL.optionalField("o", DSL.optional(DSL.list(DSL.or(DSL.intType(),
                    DSL.and(DSL.field("type", DSL.string()), DSL.field("child", self), DSL.remainder())))))));

    /**
     * The stack size of a thread that asks for none: the default of the JVM.
     */
    private static final long DEFAULT_STACK = 0;

    /**
     * A stack that holds only a few levels of {@link #HEAVY}, also once the JIT compiler has made the frames smaller.
     * The JVM raises a size this small to the smallest stack it allows.
     */
    private static final long SMALL_STACK = 64 * 1024;

    /**
     * The most levels of {@link #HEAVY} within the depth of the codecs of lists and fields, 128: each level reads an
     * optional field, a list and a field.
     */
    private static final int HEAVY_LEVELS = 42;

    @SuppressWarnings("unchecked")
    private static <T> void assertRoundTrip(final Type<?> type, final Dynamic<T> data) {
        final Object value = type.read(data).getOrThrow(AssertionError::new);
        assertThat(((Type<Object>) type).write(value, data.ops()).getOrThrow(AssertionError::new).value())
                .isEqualTo(data.value());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("de.splatgames.aether.datafixers.codec.types.Formats#all")
    @DisplayName("a linked list is read and written")
    void linkedList(final String format, final Function<String, Dynamic<?>> json) {
        assertRoundTrip(NODE.apply(TypeFamily.empty()),
                json.apply("{\"value\":\"a\",\"next\":{\"value\":\"b\",\"next\":{\"value\":\"c\"}}}"));
    }

    @Test
    @DisplayName("an error inside a nested value is reported")
    void nestedError() {
        assertThat(NODE.apply(TypeFamily.empty())
                .read(Formats.gson("{\"value\":\"a\",\"next\":{\"value\":7}}")).isError()).isTrue();
    }

    @Test
    @DisplayName("descriptions name the self reference and end")
    void describeEnds() {
        final Type<?> type = NODE.apply(TypeFamily.empty());

        assertThat(type.describe()).isEqualTo("(value: string × ?next: node)");
        assertThat(type.reference().getId()).isEqualTo("(value:string × ?next:node)");
        final Type<?> self = type.children().get(1).children().get(0);
        assertThat(self.describe()).isEqualTo("node");
        assertThat(self).hasToString("node");
        assertThat(self.children()).isEqualTo(type.children());
        assertThat(self.reference()).isEqualTo(type.reference());
        assertThat(NODE.describe()).startsWith("µnode.");
    }

    @Test
    @DisplayName("the examples of DSL.recursive work")
    void dslExamples() {
        assertRoundTrip(DSL.recursive("LinkedList", self -> DSL.optional(DSL.and(
                DSL.field("value", DSL.intType()),
                DSL.field("next", self)
        ))).apply(TypeFamily.empty()),
                Formats.gson("{\"value\":1,\"next\":{\"value\":2,\"next\":{\"value\":3,\"next\":null}}}"));
        assertRoundTrip(DSL.recursive("BinaryTree", self -> DSL.and(
                DSL.field("value", DSL.intType()),
                DSL.optionalField("left", self),
                DSL.optionalField("right", self)
        )).apply(TypeFamily.empty()),
                Formats.gson("{\"value\":5,\"left\":{\"value\":3},\"right\":{\"value\":7,\"left\":{\"value\":6}}}"));
        assertRoundTrip(DSL.recursive("Comment", self -> DSL.and(
                DSL.field("author", DSL.string()),
                DSL.field("text", DSL.string()),
                DSL.field("replies", DSL.list(self))
        )).apply(TypeFamily.empty()), Formats.gson("{\"author\":\"a\",\"text\":\"t\",\"replies\":["
                + "{\"author\":\"b\",\"text\":\"u\",\"replies\":[]}]}"));
        assertRoundTrip(DSL.recursive("Tagged", self -> DSL.taggedChoice("type",
                java.util.Map.of("leaf", DSL.remainder(), "node", DSL.field("child", self)))
        ).apply(TypeFamily.empty()), Formats.gson("{\"type\":\"node\",\"child\":{\"type\":\"leaf\"}}"));
    }

    @Test
    @DisplayName("the examples of TypeFamily.recursive work")
    void typeFamilyExamples() {
        final TypeFamily listFamily = TypeFamily.recursive(self -> {
            final Type<?> listNode = Type.product(
                    Type.field("value", Type.INT),
                    Type.field("next", self.apply(0))
            );
            return Type.optional(listNode);
        });
        assertRoundTrip(listFamily.apply(0), Formats.gson("{\"value\":1,\"next\":{\"value\":2,\"next\":null}}"));

        final TypeFamily treeFamily = TypeFamily.recursive(self -> Type.product(
                Type.field("value", Type.STRING),
                Type.product(
                        Type.optionalField("left", self.apply(0)),
                        Type.optionalField("right", self.apply(0))
                )
        ));
        assertRoundTrip(treeFamily.apply(0),
                Formats.gson("{\"value\":\"a\",\"left\":{\"value\":\"b\"},\"right\":{\"value\":\"c\"}}"));

        final TypeFamily issue = TypeFamily.recursive(self -> Type.product(
                Type.field("value", Type.STRING), Type.optional(Type.field("next", self.apply(0)))));
        assertRoundTrip(issue.apply(0), Formats.gson("{\"value\":\"a\",\"next\":{\"value\":\"b\"}}"));
    }

    @Test
    @DisplayName("a self reference inside another recursive type refers to its own definition")
    void nestedDefinitions() {
        final TypeTemplate outer = DSL.recursive("outer", o -> DSL.and(
                DSL.optionalField("o", o),
                DSL.optionalField("i", DSL.recursive("inner", i -> DSL.and(
                        DSL.optionalField("i", i), DSL.optionalField("back", o))))));

        assertRoundTrip(outer.apply(TypeFamily.empty()),
                Formats.gson("{\"o\":{\"i\":{\"i\":{\"back\":{\"o\":{}}}}}}"));
    }

    @Test
    @DisplayName("the self reference cannot read or write before the definition has returned")
    void useBeforeDefinitionReturns() {
        final AtomicReference<Type<?>> reference = new AtomicReference<>();

        assertThatThrownBy(() -> TypeFamily.recursive(self -> {
            reference.set(self.apply(0));
            self.apply(0).read(Formats.gson("{}"));
            return Type.STRING;
        })).isInstanceOf(IllegalStateException.class);
        assertThat(reference.get().describe()).isEqualTo("µ0");
        assertThatThrownBy(() -> TypeFamily.recursive(self -> {
            self.apply(0).children();
            return Type.STRING;
        })).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> TypeFamily.recursive(self -> self.apply(1)))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    @DisplayName("a rule for the recursive type reaches every nested value")
    void rulesReachNestedValues() {
        final Type<?> type = NODE.apply(TypeFamily.empty());
        final TypeRewriteRule upper = new TypeRewriteRule() {
            @Override
            public Optional<Typed<?>> rewrite(final Type<?> t, final Typed<?> input) {
                return t.reference().equals(Type.STRING.reference())
                        ? Optional.of(new Typed<>(Type.STRING, input.value().toString().toUpperCase()))
                        : Optional.empty();
            }
        };
        final Typed<?> input = type.readTyped(Formats.gson("{\"value\":\"a\",\"next\":{\"value\":\"b\"}}"))
                .map(t -> (Typed<?>) t).result().orElseThrow();

        final Typed<?> output = Rules.everywhere(GsonOps.INSTANCE, upper).apply(input);

        assertThat(output.encode(GsonOps.INSTANCE).result().orElseThrow().value())
                .hasToString("{\"value\":\"A\",\"next\":{\"value\":\"B\"}}");
    }

    /**
     * Builds a linked list of {@link #NODE} whose first node has {@code nextLevels} nodes below it.
     */
    private static Dynamic<JsonElement> chain(final int nextLevels) {
        JsonObject node = new JsonObject();
        node.addProperty("value", "last");
        for (int i = 0; i < nextLevels; i++) {
            final JsonObject parent = new JsonObject();
            parent.addProperty("value", "v" + i);
            parent.add("next", node);
            node = parent;
        }
        return new Dynamic<>(GsonOps.INSTANCE, node);
    }

    @Test
    @DisplayName("data that refers to itself as often as the codecs of fields read, MAX_RECURSION_DEPTH - 1 times, is "
            + "read and written")
    @SuppressWarnings("unchecked")
    void atTheRecursionLimit() {
        final Type<Object> type = (Type<Object>) NODE.apply(TypeFamily.empty());
        // 127 optional fields next and the field value of the last node: 128 levels of fields
        final Dynamic<JsonElement> data = chain(TypeFamily.MAX_RECURSION_DEPTH - 1);

        final Object value = type.read(data).getOrThrow(AssertionError::new);

        assertThat(type.write(value, GsonOps.INSTANCE).getOrThrow(AssertionError::new).value())
                .isEqualTo(data.value());
    }

    @Test
    @DisplayName("one level more is an error of the result")
    void aboveTheRecursionLimit() {
        final DataResult<?> result = NODE.apply(TypeFamily.empty()).read(chain(TypeFamily.MAX_RECURSION_DEPTH));
        final DataResult<?> beyond = NODE.apply(TypeFamily.empty()).read(chain(TypeFamily.MAX_RECURSION_DEPTH + 1));

        assertThat(result.error()).hasValueSatisfying(error -> assertThat(error).endsWith(
                "Codecs read lists and maps nested deeper than 128 levels"));
        assertThat(beyond.error()).hasValueSatisfying(error -> assertThat(error).endsWith(
                "nested deeper than " + TypeFamily.MAX_RECURSION_DEPTH + " levels"));
    }

    @Test
    @DisplayName("very deep data is an error of the result and no StackOverflowError")
    void veryDeepData() {
        assertThat(NODE.apply(TypeFamily.empty()).read(chain(20_000)).isError()).isTrue();
        assertThat(DSL.recursive("Comment", self -> DSL.and(
                DSL.field("text", DSL.string()),
                DSL.field("replies", DSL.list(self))
        )).apply(TypeFamily.empty()).read(comments(20_000)).isError()).isTrue();
    }

    @Test
    @DisplayName("after an error the next read starts at depth 0 again")
    void depthIsResetAfterAnError() {
        final Type<?> type = NODE.apply(TypeFamily.empty());

        assertThat(type.read(chain(TypeFamily.MAX_RECURSION_DEPTH + 1)).isError()).isTrue();
        assertThat(type.read(chain(TypeFamily.MAX_RECURSION_DEPTH - 1)).isSuccess()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("heavyFormats")
    @DisplayName("a template with several combinators per level reads and writes as many levels as the codecs of lists "
            + "and fields read, with the default stack")
    @SuppressWarnings("unchecked")
    void heavyTemplateAtTheLimit(final String format, final DynamicOps<Object> ops) throws InterruptedException {
        final Type<Object> type = (Type<Object>) HEAVY.apply(TypeFamily.empty());
        final Dynamic<Object> data = new Dynamic<>(ops, heavy(ops, HEAVY_LEVELS));

        onNewThread(DEFAULT_STACK, () -> {
            final Object value = type.read(data).getOrThrow(AssertionError::new);
            assertThat(type.write(value, ops).getOrThrow(AssertionError::new).value()).isEqualTo(data.value());
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("heavyFormats")
    @DisplayName("a stack too small for data within the limit is an error of reading and writing, no StackOverflowError")
    @SuppressWarnings("unchecked")
    void stackTooSmall(final String format, final DynamicOps<Object> ops) throws InterruptedException {
        final Type<Object> type = (Type<Object>) HEAVY.apply(TypeFamily.empty());
        final Dynamic<Object> data = new Dynamic<>(ops, heavy(ops, HEAVY_LEVELS));
        final AtomicReference<Object> value = new AtomicReference<>();
        onNewThread(DEFAULT_STACK, () -> value.set(type.read(data).getOrThrow(AssertionError::new)));
        final String message = "Recursive type 'heavy' is nested too deeply for the stack of this thread";
        final String readMessage = "Codecs read lists and maps nested deeper than the stack of the thread can hold";

        onNewThread(SMALL_STACK, () -> {
            // The outermost self reference or the outermost read of a list or field turns the overflow into an error
            assertThat(type.read(data).error()).hasValueSatisfying(error -> assertThat(error)
                    .containsAnyOf(message, readMessage));
            assertThat(type.write(value.get(), ops).error())
                    .hasValueSatisfying(error -> assertThat(error).contains(message));
            assertThat(type.read(new Dynamic<>(ops, heavy(ops, 2))).isSuccess()).as("the count starts at 0 again")
                    .isTrue();
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("jsonFormats")
    @DisplayName("data nested 1000 levels deep, MAX_DEPTH of a conversion, is an error of the result on the default "
            + "stack, read, parsed and decoded")
    void thousandLevelsOnTheDefaultStack(final String format, final DynamicOps<Object> ops)
            throws InterruptedException {
        final int levels = SnakeYamlOps.MAX_DEPTH;
        final Type<?> node = NODE.apply(TypeFamily.empty());
        final Type<?> heavy = HEAVY.apply(TypeFamily.empty());
        final Object chain = linked(ops, levels);
        final Object heavyData = heavy(ops, levels);
        final String nodeTooDeep = "nested deeper than " + TypeFamily.MAX_RECURSION_DEPTH + " levels";
        final String heavyTooDeep = "Codecs read lists and maps nested deeper than 128 levels"; // 3 for each level

        onNewThread(DEFAULT_STACK, () -> {
            assertThat(node.read(new Dynamic<>(ops, chain)).error()).hasValueSatisfying(
                    error -> assertThat(error).contains(nodeTooDeep));
            assertThat(node.codec().parse(ops, chain).error()).hasValueSatisfying(
                    error -> assertThat(error).contains(nodeTooDeep));
            assertThat(node.codec().decode(ops, chain).error()).hasValueSatisfying(
                    error -> assertThat(error).contains(nodeTooDeep));
            assertThat(heavy.read(new Dynamic<>(ops, heavyData)).error()).hasValueSatisfying(
                    error -> assertThat(error).contains(heavyTooDeep));
            assertThat(heavy.codec().decode(ops, heavyData).error()).hasValueSatisfying(
                    error -> assertThat(error).contains(heavyTooDeep));
        });
    }

    /**
     * The two JSON formats, whose trees have no limit of their own on the depth of a read.
     */
    private static Stream<Arguments> jsonFormats() {
        return Stream.of(Arguments.of("Gson", GsonOps.INSTANCE), Arguments.of("Jackson", JacksonJsonOps.INSTANCE));
    }

    /**
     * Builds data for {@link #NODE} in the tree of a format, with {@code nextLevels} nested next fields.
     */
    private static <T> T linked(final DynamicOps<T> ops, final int nextLevels) {
        T node = ops.createMap(Stream.of(Pair.of(ops.createString("value"), ops.createString("end"))));
        for (int i = 0; i < nextLevels; i++) {
            node = ops.createMap(Stream.of(Pair.of(ops.createString("value"), ops.createString("x")),
                    Pair.of(ops.createString("next"), node)));
        }
        return node;
    }

    /**
     * The three formats with their own trees for the heavy template.
     */
    private static Stream<Arguments> heavyFormats() {
        return Stream.of(Arguments.of("Gson", GsonOps.INSTANCE), Arguments.of("Jackson", JacksonJsonOps.INSTANCE),
                Arguments.of("SnakeYAML", SnakeYamlOps.INSTANCE));
    }

    /**
     * Builds data for {@link #HEAVY} in the tree of a format, {@code depth} levels deep.
     */
    private static <T> T heavy(final DynamicOps<T> ops, final int depth) {
        T node = ops.createMap(Stream.of(Pair.of(ops.createString("v"), ops.createString("end"))));
        for (int i = 0; i < depth; i++) {
            final T child = ops.createMap(Stream.of(Pair.of(ops.createString("type"), ops.createString("node")),
                    Pair.of(ops.createString("child"), node)));
            final T others = ops.createList(Stream.of(ops.createInt(1), child));
            node = ops.createMap(Stream.of(Pair.of(ops.createString("v"), ops.createString("x")),
                    Pair.of(ops.createString("o"), others)));
        }
        return node;
    }

    /**
     * Runs an action on a new thread with the given stack size and passes on what it throws.
     */
    private static void onNewThread(final long stackSize, final Runnable action) throws InterruptedException {
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                action.run();
            } catch (final Throwable t) {
                thrown.set(t);
            }
        }, "recursive-type-test", stackSize);
        thread.start();
        thread.join();
        if (thrown.get() != null) {
            throw new AssertionError("The action threw " + thrown.get(), thrown.get());
        }
    }

    /**
     * Builds comments that each have one reply, {@code depth} levels deep.
     */
    private static Dynamic<JsonElement> comments(final int depth) {
        JsonObject comment = new JsonObject();
        comment.addProperty("text", "last");
        comment.add("replies", new JsonArray());
        for (int i = 0; i < depth; i++) {
            final JsonObject parent = new JsonObject();
            parent.addProperty("text", "t");
            final JsonArray replies = new JsonArray();
            replies.add(comment);
            parent.add("replies", replies);
            comment = parent;
        }
        return new Dynamic<>(GsonOps.INSTANCE, comment);
    }
}
