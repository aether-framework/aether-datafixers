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

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaGen;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Node;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Rec;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Tagged;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Properties of {@link TypeIntrospector} on generated types: the fields found are the fields declared, in declaration
 * order, with their paths; the structure comparison ignores field order and names of aliases, but sees every other
 * difference; and every answer is the same on repeat.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("TypeIntrospector on generated types")
class TypeIntrospectorPropertyTest {

    private static final TypeReference REFERENCE = new TypeReference("generated");

    @NotNull
    static LongStream seeds() {
        return SchemaGen.seeds(400);
    }

    @NotNull
    private static Type<?> type(@NotNull final Node node) {
        return SchemaModel.schema(1, Map.of(REFERENCE, node)).require(REFERENCE);
    }

    @NotNull
    private static List<String> fields(@NotNull final Type<?> type) {
        return TypeIntrospector.extractFields(type).stream()
                .map(field -> (field.isOptional() ? "?" : "") + field.name() + " (path: " + field.path() + ")")
                .toList();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the fields found are the declared fields with their paths")
    void fieldsFoundAreDeclaredFields(final long seed) {
        final Node node = new SchemaGen(seed).node(0);

        assertThat(fields(type(node))).as("seed %d: %s", seed, node.text())
                .containsExactlyElementsOf(SchemaModel.expectedFields(node));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("hasField is true exactly for the names of the declared fields")
    void hasFieldMatchesDeclaredNames(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Node node = gen.node(0);
        final Type<?> type = type(node);
        final List<String> declared = SchemaModel.expectedFields(node);

        for (final String name : List.of("a", "name", "größe", "名前", "kind", "next", "missing")) {
            final boolean expected = declared.stream()
                    .anyMatch(entry -> entry.startsWith(name + " (") || entry.startsWith("?" + name + " ("));
            assertThat(TypeIntrospector.hasField(type, name)).as("seed %d, field %s: %s", seed, name, node.text())
                    .isEqualTo(expected);
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a type has the same structure as itself, as a copy, and as a copy with fields in another order")
    void sameStructureIgnoresOrder(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Node node = gen.node(0);
        final Node shuffled = gen.shuffled(node);
        final Type<?> type = type(node);

        assertThat(TypeIntrospector.hasSameStructure(type, type)).as("seed %d: %s", seed, node.text()).isTrue();
        assertThat(TypeIntrospector.hasSameStructure(type, type(node))).as("seed %d: %s", seed, node.text()).isTrue();
        assertThat(TypeIntrospector.hasSameStructure(type, type(shuffled)))
                .as("seed %d: %s vs %s", seed, node.text(), shuffled.text()).isTrue();
        assertThat(TypeIntrospector.hasSameStructure(type(shuffled), type))
                .as("seed %d: %s vs %s", seed, shuffled.text(), node.text()).isTrue();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the names of aliases and recursive types do not change the structure")
    void aliasNamesDoNotMatter(final long seed) {
        final Node node = new SchemaGen(seed).node(0);
        final Node renamed = SchemaModel.renamed(node);

        assertThat(TypeIntrospector.hasSameStructure(type(node), type(renamed)))
                .as("seed %d: %s vs %s", seed, node.text(), renamed.text()).isTrue();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("two types have the same structure exactly when they declare the same data")
    void sameStructureMatchesModel(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Node first = gen.node(0);
        final Node second = gen.random().nextBoolean() ? gen.node(0) : mutate(gen, first);
        final boolean same = SchemaModel.canonical(first).equals(SchemaModel.canonical(second));

        assertThat(TypeIntrospector.hasSameStructure(type(first), type(second)))
                .as("seed %d: %s vs %s", seed, first.text(), second.text()).isEqualTo(same);
        assertThat(TypeIntrospector.hasSameStructure(type(second), type(first)))
                .as("seed %d (reversed): %s vs %s", seed, second.text(), first.text()).isEqualTo(same);
    }

    @NotNull
    private static Node mutate(@NotNull final SchemaGen gen, @NotNull final Node node) {
        if (node instanceof Rec rec) {
            return gen.mutated(Map.of(REFERENCE, (Node) rec)).getOrDefault(REFERENCE, gen.shuffled(rec));
        }
        return gen.shuffled(node);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the kind of a registered record or choice follows its template")
    void kindFollowsTemplate(final long seed) {
        final Node node = new SchemaGen(seed).types().values().iterator().next();
        final TypeStructure.TypeKind expected = node instanceof Tagged
                ? TypeStructure.TypeKind.TAGGED_CHOICE
                : ((Rec) node).fields().size() == 1 ? TypeStructure.TypeKind.FIELD : TypeStructure.TypeKind.PRODUCT;

        final TypeStructure structure = TypeIntrospector.introspect(type(node));

        assertThat(structure.kind()).as("seed %d: %s", seed, node.text()).isEqualTo(expected);
        assertThat(structure.reference()).isEqualTo(REFERENCE);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("introspection is deterministic and its fields are the extracted fields")
    void introspectionIsDeterministic(final long seed) {
        final Node node = new SchemaGen(seed).node(0);
        final Type<?> type = type(node);

        final TypeStructure once = TypeIntrospector.introspect(type);
        final TypeStructure again = TypeIntrospector.introspect(type);

        assertThat(again).as("seed %d: %s", seed, node.text()).isEqualTo(once);
        assertThat(once.structurallyEquals(again)).isTrue();
        assertThat(once.hashCode()).isEqualTo(again.hashCode());
        assertThat(once.fields()).as("seed %d: %s", seed, node.text())
                .containsExactlyElementsOf(TypeIntrospector.extractFields(type));
    }
}
