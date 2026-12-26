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

package de.splatgames.aether.datafixers.schematools.diff;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaGen;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Field;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Node;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Prim;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Rec;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Laws of {@link SchemaDiffer} on generated schemas: a schema has no difference to itself or to a copy with another
 * field order, a comparison and its reverse report the same changes with sides swapped, and a known change to a
 * record is reported as exactly that change.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SchemaDiffer laws on generated schemas")
class SchemaDiffPropertyTest {

    @NotNull
    static LongStream seeds() {
        return SchemaGen.seeds(300);
    }

    @NotNull
    private static SchemaDiff diff(@NotNull final Schema source, @NotNull final Schema target) {
        return SchemaDiffer.compare(source, target).includeFieldLevel(true).diff();
    }

    @NotNull
    private static String describe(final long seed, @NotNull final Map<TypeReference, Node> first,
                                   @NotNull final Map<TypeReference, Node> second) {
        return "seed " + seed + "\nsource:\n" + SchemaModel.text(first) + "\ntarget:\n" + SchemaModel.text(second);
    }

    /**
     * Renders the changed fields of a type diff as sorted lines that do not depend on the side: the kind, the path,
     * and the two declarations.
     */
    @NotNull
    private static List<String> changes(@NotNull final TypeDiff typeDiff, final boolean swap) {
        final List<String> lines = new ArrayList<>();
        for (final FieldDiff fieldDiff : typeDiff.fieldDiffs()) {
            final String source = fieldDiff.sourceField() == null ? "-" : fieldDiff.sourceField().toString();
            final String target = fieldDiff.targetField() == null ? "-" : fieldDiff.targetField().toString();
            final DiffKind kind = swap ? mirror(fieldDiff.kind()) : fieldDiff.kind();
            lines.add(kind + " " + (swap ? target + " | " + source : source + " | " + target));
        }
        lines.sort(null);
        return lines;
    }

    @NotNull
    private static DiffKind mirror(@NotNull final DiffKind kind) {
        return switch (kind) {
            case ADDED -> DiffKind.REMOVED;
            case REMOVED -> DiffKind.ADDED;
            default -> kind;
        };
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a schema compared with itself has no change")
    void schemaComparedWithItselfHasNoChange(final long seed) {
        final Map<TypeReference, Node> types = new SchemaGen(seed).types();
        final Schema schema = SchemaModel.schema(1, types);

        final SchemaDiff diff = diff(schema, schema);

        assertThat(diff.hasChanges()).as(describe(seed, types, types)).isFalse();
        assertThat(diff.totalChangeCount()).as(describe(seed, types, types)).isZero();
        assertThat(diff.commonTypes()).as(describe(seed, types, types)).isEqualTo(types.keySet());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("two schemas built from the same templates have no change")
    void schemasFromSameTemplatesHaveNoChange(final long seed) {
        final Map<TypeReference, Node> types = new SchemaGen(seed).types();

        final SchemaDiff diff = diff(SchemaModel.schema(1, types), SchemaModel.schema(2, types));

        assertThat(diff.hasChanges()).as(describe(seed, types, types)).isFalse();
        assertThat(diff.typeDiffs().values()).as(describe(seed, types, types))
                .allSatisfy(typeDiff -> assertThat(typeDiff.fieldDiffs())
                        .allSatisfy(fieldDiff -> assertThat(fieldDiff.kind()).isEqualTo(DiffKind.UNCHANGED)));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("another order of fields is no change")
    void fieldOrderIsNoChange(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Map<TypeReference, Node> types = gen.types();
        final Map<TypeReference, Node> shuffled = new LinkedHashMap<>();
        types.forEach((reference, node) -> shuffled.put(reference, gen.shuffled(node)));

        final SchemaDiff diff = diff(SchemaModel.schema(1, types), SchemaModel.schema(2, shuffled));

        assertThat(diff.typeDiffs().values().stream()
                .flatMap(typeDiff -> typeDiff.fieldDiffs().stream())
                .filter(FieldDiff::isChanged)
                .map(FieldDiff::toString))
                .as(describe(seed, types, shuffled))
                .isEmpty();
        assertThat(diff.hasChanges()).as(describe(seed, types, shuffled)).isFalse();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the reverse comparison reports the same changes with the sides swapped")
    void reverseComparisonMirrors(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Map<TypeReference, Node> first = gen.types();
        final Map<TypeReference, Node> second = gen.random().nextBoolean() ? gen.mutated(first) : gen.types();
        final Schema a = SchemaModel.schema(1, first);
        final Schema b = SchemaModel.schema(2, second);

        final SchemaDiff forward = diff(a, b);
        final SchemaDiff backward = diff(b, a);

        final String message = describe(seed, first, second);
        assertThat(forward.addedTypes()).as(message).isEqualTo(backward.removedTypes());
        assertThat(forward.removedTypes()).as(message).isEqualTo(backward.addedTypes());
        assertThat(forward.commonTypes()).as(message).isEqualTo(backward.commonTypes());
        assertThat(forward.hasChanges()).as(message).isEqualTo(backward.hasChanges());
        assertThat(forward.totalChangeCount()).as(message).isEqualTo(backward.totalChangeCount());
        for (final TypeReference reference : forward.commonTypes()) {
            final TypeDiff there = forward.typeDiff(reference).orElseThrow();
            final TypeDiff back = backward.typeDiff(reference).orElseThrow();
            assertThat(changes(there, false)).as(message + "\ntype " + reference.getId())
                    .isEqualTo(changes(back, true));
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the comparison is deterministic, in the order of its field differences as well")
    void comparisonIsDeterministic(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Map<TypeReference, Node> first = gen.types();
        final Map<TypeReference, Node> second = gen.mutated(first);

        final SchemaDiff once = diff(SchemaModel.schema(1, first), SchemaModel.schema(2, second));
        final SchemaDiff again = diff(SchemaModel.schema(1, first), SchemaModel.schema(2, second));

        assertThat(again.addedTypes()).isEqualTo(once.addedTypes());
        assertThat(again.removedTypes()).isEqualTo(once.removedTypes());
        for (final TypeReference reference : once.commonTypes()) {
            assertThat(again.typeDiff(reference).orElseThrow().fieldDiffs().stream().map(FieldDiff::toString))
                    .as(describe(seed, first, second))
                    .containsExactlyElementsOf(once.typeDiff(reference).orElseThrow().fieldDiffs().stream()
                            .map(FieldDiff::toString).toList());
        }
        assertThat(again.totalChangeCount()).isEqualTo(once.totalChangeCount());
        final Schema a = SchemaModel.schema(1, first);
        final Schema b = SchemaModel.schema(2, second);
        final SchemaDiff same = diff(a, b);
        assertThat(diff(a, b)).as(describe(seed, first, second)).isEqualTo(same).hasSameHashCodeAs(same);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a new primitive field in a record is reported as exactly one new field")
    void newFieldIsOneAddition(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Rec before = gen.record(1);
        final String name = freeName(before);
        final Prim prim = gen.prim();
        final List<Field> fields = new ArrayList<>(before.fields());
        fields.add(gen.random().nextInt(fields.size() + 1), new Field(name, false, prim));
        final Rec after = new Rec(fields);

        assertThat(changedLines(before, after)).as("seed %d: %s -> %s", seed, before.text(), after.text())
                .containsExactly("+" + name + ": " + prim.kind());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a removed primitive field of a record is reported as exactly one removed field")
    void removedFieldIsOneRemoval(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Rec base = gen.record(1);
        final String name = freeName(base);
        final Prim prim = gen.prim();
        final List<Field> fields = new ArrayList<>(base.fields());
        fields.add(gen.random().nextInt(fields.size() + 1), new Field(name, true, prim));
        final Rec before = new Rec(fields);

        assertThat(changedLines(before, base)).as("seed %d: %s -> %s", seed, before.text(), base.text())
                .containsExactly("-" + name + ": " + prim.kind());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("another primitive or presence of a field is reported as exactly one modified field")
    void changedFieldIsOneModification(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Rec base = gen.record(1);
        final String name = freeName(base);
        final Prim from = gen.prim();
        final boolean toggle = gen.random().nextBoolean();
        Prim to = gen.prim();
        while (!toggle && to.equals(from)) {
            to = gen.prim();
        }
        final boolean optional = gen.random().nextBoolean();
        final int at = gen.random().nextInt(base.fields().size() + 1);
        final List<Field> beforeFields = new ArrayList<>(base.fields());
        beforeFields.add(at, new Field(name, optional, from));
        final List<Field> afterFields = new ArrayList<>(base.fields());
        afterFields.add(at, new Field(name, toggle != optional, to));

        final String presence = !toggle ? "" : optional ? " (optional -> required)" : " (required -> optional)";
        assertThat(changedLines(new Rec(beforeFields), new Rec(afterFields)))
                .as("seed %d", seed)
                .containsExactly("~" + name + ": " + from.kind() + " -> " + to.kind() + presence);
    }

    @NotNull
    private static String freeName(@NotNull final Rec rec) {
        final List<String> used = rec.fields().stream().map(Field::name).toList();
        return "added_" + used.size() + "_" + String.join("", used).length();
    }

    @NotNull
    private static List<String> changedLines(@NotNull final Rec before, @NotNull final Rec after) {
        final TypeReference reference = SchemaGen.REFERENCES.get(0);
        final SchemaDiff diff = diff(SchemaModel.schema(1, Map.of(reference, before)),
                SchemaModel.schema(2, Map.of(reference, after)));
        return diff.typeDiff(reference).orElseThrow().fieldDiffs().stream()
                .filter(FieldDiff::isChanged)
                .map(FieldDiff::toString)
                .collect(Collectors.toList());
    }
}
