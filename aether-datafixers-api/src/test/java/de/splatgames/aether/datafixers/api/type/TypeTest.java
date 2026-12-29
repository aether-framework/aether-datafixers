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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.util.Either;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contract of the factories of {@link Type}: references, descriptions, children and declared types as the JavaDoc
 * states them, and reading and writing of each kind.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Type factories")
class TypeTest {

    @Nested
    @DisplayName("describe and reference")
    class Describe {

        @Test
        @DisplayName("primitives, lists, optionals, products, sums, fields and aliases describe themselves literally")
        void literalDescriptions() {
            assertThat(Type.STRING.describe()).isEqualTo("string");
            assertThat(Type.list(Type.INT).describe()).isEqualTo("List<int>");
            assertThat(Type.optional(Type.LONG).describe()).isEqualTo("Optional<long>");
            assertThat(Type.product(Type.STRING, Type.INT).describe()).isEqualTo("(string × int)");
            assertThat(Type.sum(Type.BOOL, Type.DOUBLE).describe()).isEqualTo("(bool + double)");
            assertThat(Type.field("a", Type.FLOAT).describe()).isEqualTo("a: float");
            assertThat(Type.optionalField("a", Type.BYTE).describe()).isEqualTo("?a: byte");
            assertThat(Type.named("Pos", Type.SHORT).describe()).isEqualTo("Pos=short");
            assertThat(Type.PASSTHROUGH.describe()).isEqualTo("...");
        }

        @Test
        @DisplayName("references are built from the references of the parts")
        void references() {
            assertThat(Type.list(Type.INT).reference().getId()).isEqualTo("list[int]");
            assertThat(Type.optional(Type.INT).reference().getId()).isEqualTo("optional[int]");
            assertThat(Type.product(Type.STRING, Type.INT).reference().getId()).isEqualTo("(string × int)");
            assertThat(Type.sum(Type.STRING, Type.INT).reference().getId()).isEqualTo("(string + int)");
            assertThat(Type.field("a", Type.INT).reference().getId()).isEqualTo("a:int");
            assertThat(Type.optionalField("a", Type.INT).reference().getId()).isEqualTo("?a:int");
            assertThat(Type.named("Pos", Type.INT).reference().getId()).isEqualTo("Pos");
            assertThat(Type.PASSTHROUGH.reference().getId()).isEqualTo("passthrough");
        }
    }

    @Nested
    @DisplayName("children and declared type")
    class Children {

        @Test
        @DisplayName("follow the table of the JavaDoc of children()")
        void childrenTable() {
            assertThat(Type.INT.children()).isEmpty();
            assertThat(Type.list(Type.INT).children()).containsExactly(Type.INT);
            assertThat(Type.optional(Type.INT).children()).containsExactly(Type.INT);
            assertThat(Type.product(Type.STRING, Type.INT).children()).containsExactly(Type.STRING, Type.INT);
            assertThat(Type.sum(Type.STRING, Type.INT).children()).containsExactly(Type.STRING, Type.INT);
            assertThat(Type.field("a", Type.INT).children()).containsExactly(Type.INT);
            assertThat(Type.named("L", Type.list(Type.INT)).children()).containsExactly(Type.INT);
            assertThat(Type.named("P", Type.INT).children()).isEmpty();
        }

        @Test
        @DisplayName("children() cannot be changed")
        void childrenUnmodifiable() {
            assertThatThrownBy(() -> Type.list(Type.INT).children().add(Type.BOOL))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        @DisplayName("an alias declares what its target declares; other types declare themselves")
        void declaredType() {
            final Type<Integer> field = Type.field("a", Type.INT);
            assertThat(Type.named("A", Type.named("B", field)).declaredType()).isSameAs(field);
            assertThat(field.declaredType()).isSameAs(field);
            assertThat(Type.INT.declaredType()).isSameAs(Type.INT);
        }

        @Test
        @DisplayName("a recursive type has the children and the declared type of its definition")
        void recursiveType() {
            final Type<?> node = TypeFamily.recursive("node", self -> Type.product(Type.field("v", Type.INT),
                    Type.optionalField("next", self.apply(0)))).apply(0);
            assertThat(node.children()).hasSize(2);
            assertThat(node.describe()).isEqualTo("(v: int × ?next: node)");
        }
    }

    @Nested
    @DisplayName("reading and writing")
    class ReadWrite {

        @org.jetbrains.annotations.NotNull
        private Dynamic<Object> dynamic(@org.jetbrains.annotations.NotNull final Object value) {
            return new Dynamic<>(TestOps.INSTANCE, value);
        }

        @Test
        @DisplayName("a sum reads the left side first and writes the side the value holds")
        void sum() {
            final Type<Either<Integer, String>> sum = Type.sum(Type.INT, Type.STRING);
            assertThat(sum.read(dynamic(5)).result()).contains(Either.left(5));
            assertThat(sum.read(dynamic("x")).result()).contains(Either.right("x"));
            assertThat(sum.read(dynamic(true)).isError()).isTrue();
            assertThat(sum.write(Either.right("y"), TestOps.INSTANCE).result().map(Dynamic::value)).contains("y");
        }

        @Test
        @DisplayName("an optional field is absent when missing, an error when it holds a wrong value")
        void optionalField() {
            final Type<Optional<Integer>> type = Type.optionalField("a", Type.INT);
            assertThat(type.read(dynamic(Map.of())).result()).contains(Optional.empty());
            assertThat(type.read(dynamic(Map.of("a", 1))).result()).contains(Optional.of(1));
            assertThat(type.read(dynamic(Map.of("a", "x"))).error()).contains("Not a number: x");
            assertThat(type.write(Optional.empty(), TestOps.INSTANCE).result().map(Dynamic::value))
                    .contains(Map.of());
        }

        @Test
        @DisplayName("a field reports its missing name and reads only from an object")
        void field() {
            final Type<Integer> type = Type.field("a", Type.INT);
            assertThat(type.read(dynamic(Map.of())).error()).contains("Missing field: a");
            assertThat(type.read(dynamic(List.of(1))).error()).contains("Expected an object, but found: a list");
            assertThat(type.write(3, TestOps.INSTANCE).result().map(Dynamic::value)).contains(Map.of("a", 3));
        }

        @Test
        @DisplayName("passthrough reads anything and writes it back below the fields of a prefix")
        void passthrough() {
            final Dynamic<Object> data = dynamic(Map.of("x", 1, "y", 2));
            assertThat(Type.PASSTHROUGH.read(data).result().<Object>map(Dynamic::value)).contains(data.value());
            final Type<Pair<Integer, Dynamic<?>>> product = Type.product(Type.field("x", Type.INT), Type.PASSTHROUGH);
            assertThat(product.write(Pair.of(9, data), TestOps.INSTANCE).result().map(Dynamic::value))
                    .contains(Map.of("x", 9, "y", 2));
        }

        @Test
        @DisplayName("readTyped keeps the type and the value read")
        void readTyped() {
            final Typed<List<Integer>> typed = Type.list(Type.INT).readTyped(dynamic(List.of(1, 2))).result()
                    .orElseThrow();
            assertThat(typed.type().describe()).isEqualTo("List<int>");
            assertThat(typed.value()).containsExactly(1, 2);
        }
    }
}
