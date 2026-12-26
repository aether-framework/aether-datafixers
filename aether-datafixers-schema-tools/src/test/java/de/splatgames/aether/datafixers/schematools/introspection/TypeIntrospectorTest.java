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

package de.splatgames.aether.datafixers.schematools.introspection;

import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.schematools.introspection.TypeStructure.TypeKind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link TypeIntrospector}.
 */
@DisplayName("TypeIntrospector")
class TypeIntrospectorTest {

    @Nested
    @DisplayName("introspect()")
    class IntrospectMethod {

        @Test
        @DisplayName("introspects primitive type")
        void introspectsPrimitiveType() {
            final TypeStructure structure = TypeIntrospector.introspect(Type.STRING);

            assertThat(structure).isNotNull();
            assertThat(structure.kind()).isEqualTo(TypeKind.PRIMITIVE);
            assertThat(structure.fields()).isEmpty();
        }

        @Test
        @DisplayName("introspects int type")
        void introspectsIntType() {
            final TypeStructure structure = TypeIntrospector.introspect(Type.INT);

            assertThat(structure.kind()).isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("introspects bool type")
        void introspectsBoolType() {
            final TypeStructure structure = TypeIntrospector.introspect(Type.BOOL);

            assertThat(structure.kind()).isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("throws on null type")
        void throwsOnNullType() {
            assertThatThrownBy(() -> TypeIntrospector.introspect(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("extractFields()")
    class ExtractFieldsMethod {

        @Test
        @DisplayName("returns empty list for primitive type")
        void returnsEmptyListForPrimitiveType() {
            final List<FieldInfo> fields = TypeIntrospector.extractFields(Type.STRING);

            assertThat(fields).isEmpty();
        }

        @Test
        @DisplayName("extracts fields from field type template")
        void extractsFieldsFromFieldTypeTemplate() {
            final TypeTemplate template = DSL.field("name", DSL.string());
            final Type<?> type = template.apply(TypeFamily.empty());

            final List<FieldInfo> fields = TypeIntrospector.extractFields(type);

            assertThat(fields).hasSize(1);
            assertThat(fields.get(0).name()).isEqualTo("name");
            assertThat(fields.get(0).isOptional()).isFalse();
        }

        @Test
        @DisplayName("handles optional field type")
        void handlesOptionalFieldType() {
            final TypeTemplate template = DSL.optionalField("health", DSL.intType());
            final Type<?> type = template.apply(TypeFamily.empty());

            final List<FieldInfo> fields = TypeIntrospector.extractFields(type);

            assertThat(fields).hasSize(1);
            assertThat(fields.get(0).name()).isEqualTo("health");
            assertThat(fields.get(0).isOptional()).isTrue();
            assertThat(fields.get(0).fieldType()).isSameAs(Type.INT);
        }

        @Test
        @DisplayName("extracts multiple fields from compound type")
        void extractsMultipleFieldsFromCompoundType() {
            final TypeTemplate template = DSL.and(
                    DSL.field("name", DSL.string()),
                    DSL.field("level", DSL.intType())
            );
            final Type<?> type = template.apply(TypeFamily.empty());

            final List<FieldInfo> fields = TypeIntrospector.extractFields(type);

            assertThat(fields).hasSize(2);
            assertThat(fields).extracting(FieldInfo::name)
                    .containsExactlyInAnyOrder("name", "level");
        }

        @Test
        @DisplayName("throws on null type")
        void throwsOnNullType() {
            assertThatThrownBy(() -> TypeIntrospector.extractFields(null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("hasField()")
    class HasFieldMethod {

        @Test
        @DisplayName("returns true when field exists")
        void returnsTrueWhenFieldExists() {
            final TypeTemplate template = DSL.field("name", DSL.string());
            final Type<?> type = template.apply(TypeFamily.empty());

            assertThat(TypeIntrospector.hasField(type, "name")).isTrue();
        }

        @Test
        @DisplayName("returns false when field does not exist")
        void returnsFalseWhenFieldDoesNotExist() {
            final TypeTemplate template = DSL.field("name", DSL.string());
            final Type<?> type = template.apply(TypeFamily.empty());

            assertThat(TypeIntrospector.hasField(type, "age")).isFalse();
        }

        @Test
        @DisplayName("returns false for primitive type")
        void returnsFalseForPrimitiveType() {
            assertThat(TypeIntrospector.hasField(Type.STRING, "anything")).isFalse();
        }

        @Test
        @DisplayName("throws on null type")
        void throwsOnNullType() {
            assertThatThrownBy(() -> TypeIntrospector.hasField(null, "name"))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        @DisplayName("throws on null field name")
        void throwsOnNullFieldName() {
            assertThatThrownBy(() -> TypeIntrospector.hasField(Type.STRING, null))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("determineKind()")
    class DetermineKindMethod {

        @Test
        @DisplayName("returns PRIMITIVE for string type")
        void returnsPrimitiveForStringType() {
            assertThat(TypeIntrospector.determineKind(Type.STRING))
                    .isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("returns PRIMITIVE for int type")
        void returnsPrimitiveForIntType() {
            assertThat(TypeIntrospector.determineKind(Type.INT))
                    .isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("returns PRIMITIVE for bool type")
        void returnsPrimitiveForBoolType() {
            assertThat(TypeIntrospector.determineKind(Type.BOOL))
                    .isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("returns PRIMITIVE for long type")
        void returnsPrimitiveForLongType() {
            assertThat(TypeIntrospector.determineKind(Type.LONG))
                    .isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("returns PRIMITIVE for double type")
        void returnsPrimitiveForDoubleType() {
            assertThat(TypeIntrospector.determineKind(Type.DOUBLE))
                    .isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("returns PRIMITIVE for float type")
        void returnsPrimitiveForFloatType() {
            assertThat(TypeIntrospector.determineKind(Type.FLOAT))
                    .isEqualTo(TypeKind.PRIMITIVE);
        }

        @Test
        @DisplayName("returns FIELD for field type")
        void returnsFieldForFieldType() {
            final TypeTemplate template = DSL.field("test", DSL.string());
            final Type<?> type = template.apply(TypeFamily.empty());

            assertThat(TypeIntrospector.determineKind(type))
                    .isEqualTo(TypeKind.FIELD);
        }

        @Test
        @DisplayName("returns LIST for list type")
        void returnsListForListType() {
            final TypeTemplate template = DSL.list(DSL.string());
            final Type<?> type = template.apply(TypeFamily.empty());

            assertThat(TypeIntrospector.determineKind(type))
                    .isEqualTo(TypeKind.LIST);
        }

        @Test
        @DisplayName("throws on null type")
        void throwsOnNullType() {
            assertThatThrownBy(() -> TypeIntrospector.determineKind(null))
                    .isInstanceOf(NullPointerException.class);
        }

        @ParameterizedTest(name = "{0} is {1}")
        @MethodSource("de.splatgames.aether.datafixers.schematools.introspection.TypeIntrospectorTest#nestedKinds")
        @DisplayName("decides by the outermost type, whatever stands inside it")
        void decidesByOutermostType(@NotNull final String name, @NotNull final TypeKind expected,
                                    @NotNull final Type<?> type) {
            assertThat(TypeIntrospector.determineKind(type)).as(type.describe()).isEqualTo(expected);
        }
    }

    @NotNull
    static Stream<Arguments> nestedKinds() {
        final Type<?> product = Type.product(Type.field("a", Type.INT), Type.field("b", Type.STRING));
        final Type<?> sum = Type.sum(Type.INT, Type.BOOL);
        final Type<?> choice = Type.taggedChoice("kind", Map.of("dot", Type.PASSTHROUGH));
        final Type<?> recursive = DSL.recursive("Node", self -> DSL.or(DSL.intType(), DSL.list(self)))
                .apply(TypeFamily.empty());
        final Type<?> recursiveProduct = DSL.recursive("Chain", self -> DSL.and(DSL.field("v", DSL.intType()),
                DSL.optionalField("next", self))).apply(TypeFamily.empty());
        return Stream.of(
                Arguments.of("sum of a product", TypeKind.SUM, Type.sum(Type.product(Type.INT, Type.STRING), Type.BOOL)),
                Arguments.of("sum with a product on the right", TypeKind.SUM, Type.sum(Type.BOOL, product)),
                Arguments.of("sum of two products", TypeKind.SUM, Type.sum(product, product)),
                Arguments.of("product of a sum", TypeKind.PRODUCT, Type.product(sum, Type.field("c", Type.INT))),
                Arguments.of("product of two sums", TypeKind.PRODUCT, Type.product(sum, sum)),
                Arguments.of("list of a product", TypeKind.LIST, Type.list(product)),
                Arguments.of("list of a sum", TypeKind.LIST, Type.list(sum)),
                Arguments.of("optional of a product", TypeKind.OPTIONAL, Type.optional(product)),
                Arguments.of("optional of a sum", TypeKind.OPTIONAL, Type.optional(sum)),
                Arguments.of("sum of a list of a product", TypeKind.SUM, Type.sum(Type.list(product), Type.INT)),
                Arguments.of("sum of an optional product", TypeKind.SUM,
                        Type.sum(Type.STRING, Type.optional(product))),
                Arguments.of("sum of a tagged choice", TypeKind.SUM, Type.sum(choice, Type.INT)),
                Arguments.of("product of a tagged choice", TypeKind.PRODUCT, Type.product(choice, product)),
                Arguments.of("sum of a named product", TypeKind.SUM, Type.sum(Type.named("P", product), Type.INT)),
                Arguments.of("named sum of a product", TypeKind.NAMED, Type.named("S", Type.sum(product, Type.INT))),
                Arguments.of("field holding a sum of a product", TypeKind.FIELD, Type.field("f", Type.sum(product,
                        Type.INT))),
                Arguments.of("sum of fields named with the operators", TypeKind.SUM,
                        Type.sum(Type.field("a × b", Type.INT), Type.field("c = d", Type.INT))),
                Arguments.of("product of fields named with the operators", TypeKind.PRODUCT,
                        Type.product(Type.field("a + b", Type.INT), Type.field("list[x]", Type.INT))),
                Arguments.of("recursive sum with a list of itself", TypeKind.SUM, recursive),
                Arguments.of("recursive product", TypeKind.PRODUCT, recursiveProduct),
                Arguments.of("sum of a recursive product", TypeKind.SUM, Type.sum(recursiveProduct, Type.INT)),
                Arguments.of("list of a recursive sum", TypeKind.LIST, Type.list(recursive)));
    }

    @Nested
    @DisplayName("Edge Cases")
    class EdgeCases {

        @Test
        @DisplayName("handles nested compound types")
        void handlesNestedCompoundTypes() {
            final TypeTemplate inner = DSL.and(
                    DSL.field("x", DSL.intType()),
                    DSL.field("y", DSL.intType())
            );
            final TypeTemplate outer = DSL.and(
                    DSL.field("name", DSL.string()),
                    DSL.field("position", inner)
            );
            final Type<?> type = outer.apply(TypeFamily.empty());

            final List<FieldInfo> fields = TypeIntrospector.extractFields(type);

            assertThat(fields).isNotEmpty();
            assertThat(fields).extracting(FieldInfo::name)
                    .contains("name", "position", "x", "y");
        }

        @Test
        @DisplayName("handles optional field types")
        void handlesOptionalFieldTypes() {
            final TypeTemplate template = DSL.optionalField("optional", DSL.string());
            final Type<?> type = template.apply(TypeFamily.empty());

            final TypeStructure structure = TypeIntrospector.introspect(type);

            assertThat(structure.kind()).isEqualTo(TypeKind.FIELD);
        }

        @Test
        @DisplayName("handles list of complex types")
        void handlesListOfComplexTypes() {
            final TypeTemplate element = DSL.field("name", DSL.string());
            final TypeTemplate template = DSL.list(element);
            final Type<?> type = template.apply(TypeFamily.empty());

            final TypeStructure structure = TypeIntrospector.introspect(type);

            assertThat(structure.kind()).isEqualTo(TypeKind.LIST);
            assertThat(structure.children()).hasSize(1);
        }

        @Test
        @DisplayName("handles passthrough type")
        void handlesPassthroughType() {
            final Type<?> type = Type.PASSTHROUGH;

            final TypeStructure structure = TypeIntrospector.introspect(type);

            assertThat(structure.kind()).isEqualTo(TypeKind.PASSTHROUGH);
        }
    }
}
