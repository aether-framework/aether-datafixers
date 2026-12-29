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

package de.splatgames.aether.datafixers.core.traversal;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that a field hands its whole value to its one child, whatever kind of value that is.
 */
@DisplayName("Children of a field")
class FieldChildrenTest {

    private static <A> void assertOneChild(final Type<A> type, final Type<?> childType, final A value) {
        final Typed<A> typed = new Typed<>(type, value);
        final List<Typed<?>> children = typed.children(GsonOps.INSTANCE).result().orElseThrow();
        assertThat(children).hasSize(1);
        assertThat(children.get(0).type()).isSameAs(childType);
        assertThat(children.get(0).value()).isEqualTo(value);
        assertThat(typed.withChildren(GsonOps.INSTANCE, children).result()).contains(typed);
    }

    private static TypeRewriteRule addOneToEveryInt() {
        return new TypeRewriteRule() {
            @Override
            public Optional<Typed<?>> rewrite(final Type<?> type, final Typed<?> input) {
                return type == Type.INT
                        ? Optional.of(new Typed<>(Type.INT, (Integer) input.value() + 1))
                        : Optional.empty();
            }
        };
    }

    private static <A> A rewriteAll(final Type<A> type, final A value) {
        final Typed<A> typed = new Typed<>(type, value);
        @SuppressWarnings("unchecked")
        final A result = (A) Rules.everywhere(GsonOps.INSTANCE, addOneToEveryInt())
                .rewrite(type, typed).orElseThrow().value();
        return result;
    }

    @Test
    @DisplayName("a list, an optional, a pair and an either are one child")
    void wholeValueIsTheChild() {
        final Type<List<Integer>> list = Type.list(Type.INT);
        assertOneChild(Type.field("v", list), list, List.of(1, 2));
        assertOneChild(Type.field("v", list), list, List.of());

        final Type<Optional<Integer>> optional = Type.optional(Type.INT);
        assertOneChild(Type.field("v", optional), optional, Optional.of(1));
        assertOneChild(Type.field("v", optional), optional, Optional.empty());

        final Type<Pair<Integer, Integer>> pair = Type.product(Type.INT, Type.INT);
        assertOneChild(Type.field("v", pair), pair, Pair.of(1, 2));

        final Type<Either<Integer, String>> either = Type.sum(Type.INT, Type.STRING);
        assertOneChild(Type.field("v", either), either, Either.left(1));
        assertOneChild(Type.field("v", either), either, Either.right("a"));
    }

    @Test
    @DisplayName("an alias of a field behaves like the field")
    void aliasOfAField() {
        final Type<List<Integer>> list = Type.list(Type.INT);
        final Type<List<Integer>> alias = Type.named("a", Type.named("b", Type.field("v", list)));
        assertOneChild(alias, list, List.of(1, 2));
        assertThat(rewriteAll(alias, List.of(1, 2))).isEqualTo(List.of(2, 3));
    }

    @Test
    @DisplayName("an optional field has its present value as child")
    void optionalField() {
        final Type<List<Integer>> list = Type.list(Type.INT);
        final Type<Optional<List<Integer>>> field = Type.optionalField("v", list);
        assertThat(rewriteAll(field, Optional.of(List.of(1, 2)))).isEqualTo(Optional.of(List.of(2, 3)));
        assertThat(new Typed<>(field, Optional.<List<Integer>>empty()).children(GsonOps.INSTANCE).result())
                .contains(List.of());
    }

    @Test
    @DisplayName("rules reach the values inside lists, optionals, pairs and eithers of a field")
    void rulesReachNestedValues() {
        assertThat(rewriteAll(Type.field("v", Type.list(Type.INT)), List.of(1, 2))).isEqualTo(List.of(2, 3));
        assertThat(rewriteAll(Type.field("v", Type.list(Type.list(Type.INT))), List.of(List.of(1), List.of(2))))
                .isEqualTo(List.of(List.of(2), List.of(3)));
        assertThat(rewriteAll(Type.field("v", Type.optional(Type.INT)), Optional.of(1))).isEqualTo(Optional.of(2));
        assertThat(rewriteAll(Type.field("v", Type.product(Type.INT, Type.INT)), Pair.of(1, 2)))
                .isEqualTo(Pair.of(2, 3));
        assertThat(rewriteAll(Type.field("v", Type.sum(Type.INT, Type.STRING)), Either.left(1)))
                .isEqualTo(Either.left(2));
        assertThat(rewriteAll(Type.field("a", Type.field("b", Type.list(Type.INT))), List.of(1)))
                .isEqualTo(List.of(2));
    }

    @Test
    @DisplayName("rules reach every level of a recursive type with a field around its list")
    void recursiveType() {
        final Type<?> tree = TypeFamily.recursive("tree", self -> Type.product(
                Type.field("value", Type.INT),
                Type.field("children", Type.list(self.apply(0))))).apply(0);
        final Dynamic<?> data = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(
                "{\"value\":1,\"children\":[{\"value\":2,\"children\":[]},{\"value\":3,\"children\":[]}]}"));
        final Typed<?> read = tree.readTyped(data).result().orElseThrow();
        final Typed<?> rewritten = Rules.everywhere(GsonOps.INSTANCE, addOneToEveryInt())
                .rewrite(tree, read).orElseThrow();
        assertThat(rewritten.encode(GsonOps.INSTANCE).result().orElseThrow().value()).isEqualTo(JsonParser.parseString(
                "{\"value\":2,\"children\":[{\"value\":3,\"children\":[]},{\"value\":4,\"children\":[]}]}"));
    }

    @Test
    @DisplayName("a tagged choice with two variants has no pair of children")
    void taggedChoiceWithTwoVariants() {
        final Type<Pair<String, Dynamic<?>>> choice = Type.taggedChoice("type", Map.of(
                "a", Type.field("x", Type.INT), "b", Type.field("y", Type.STRING)));
        final Dynamic<?> data = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{\"type\":\"a\",\"x\":1}"));
        final Typed<Pair<String, Dynamic<?>>> typed = choice.readTyped(data).result().orElseThrow();
        assertThat(typed.children(GsonOps.INSTANCE).result()).contains(List.of());
        assertThat(typed.withChildren(GsonOps.INSTANCE, List.of()).result()).contains(typed);
    }
}
