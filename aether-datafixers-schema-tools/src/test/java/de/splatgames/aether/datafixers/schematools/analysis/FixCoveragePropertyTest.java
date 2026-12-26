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

package de.splatgames.aether.datafixers.schematools.analysis;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaGen;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Node;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Properties of the fix coverage of {@link MigrationAnalyzer} on generated chains of schemas: without fixes the gaps
 * are exactly the changed types, a fix never adds a gap, a fix for every changed type covers everything, and another
 * order of fields needs no fix.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Fix coverage on generated schema chains")
class FixCoveragePropertyTest {

    @NotNull
    static LongStream seeds() {
        return SchemaGen.seeds(100);
    }

    /**
     * A chain of schema versions 10, 20, 30... with their types.
     */
    private record Chain(@NotNull List<Map<TypeReference, Node>> versions) {

        int version(final int index) {
            return (index + 1) * 10;
        }

        @NotNull
        String text() {
            final StringBuilder text = new StringBuilder();
            for (int index = 0; index < this.versions.size(); index++) {
                text.append("v").append(this.version(index)).append(":\n")
                        .append(SchemaModel.text(this.versions.get(index))).append('\n');
            }
            return text.toString();
        }
    }

    /**
     * A fix of a type for one step of the chain, from the version of the step to the next.
     */
    private record Fix(@NotNull TypeReference type, int step) {
    }

    @NotNull
    private static Chain chain(@NotNull final SchemaGen gen) {
        final int count = 2 + gen.random().nextInt(3);
        final List<Map<TypeReference, Node>> versions = new ArrayList<>();
        versions.add(gen.types());
        while (versions.size() < count) {
            versions.add(gen.mutated(versions.get(versions.size() - 1)));
        }
        return new Chain(versions);
    }

    @NotNull
    private static FixCoverage coverage(@NotNull final Chain chain, @NotNull final Set<Fix> fixes) {
        final DataFixerBootstrap bootstrap = new DataFixerBootstrap() {
            @Override
            public void registerSchemas(@NotNull final SchemaRegistry schemas) {
                for (int index = 0; index < chain.versions().size(); index++) {
                    schemas.register(SchemaModel.schema(chain.version(index), chain.versions().get(index)));
                }
            }

            @Override
            public void registerFixes(@NotNull final FixRegistrar registrar) {
                for (final Fix fix : fixes) {
                    registrar.register(fix.type(), QuickFix.simple(
                            "fix_" + fix.type().getId() + "_" + fix.step(),
                            chain.version(fix.step()), chain.version(fix.step() + 1), dynamic -> dynamic));
                }
            }
        };
        return MigrationAnalyzer.forBootstrap(bootstrap)
                .from(chain.version(0))
                .to(chain.version(chain.versions().size() - 1))
                .analyzeCoverage();
    }

    /**
     * The gaps the model predicts without fixes: added and removed types, and common types whose canonical forms
     * differ, rendered as {@code type reason from->to}.
     */
    @NotNull
    private static Set<String> expectedGaps(@NotNull final Chain chain) {
        final Set<String> result = new TreeSet<>();
        for (int step = 0; step + 1 < chain.versions().size(); step++) {
            final Map<TypeReference, Node> before = chain.versions().get(step);
            final Map<TypeReference, Node> after = chain.versions().get(step + 1);
            final String range = " " + chain.version(step) + "->" + chain.version(step + 1);
            for (final TypeReference reference : SchemaGen.REFERENCES) {
                @Nullable final Node old = before.get(reference);
                @Nullable final Node now = after.get(reference);
                if (old == null && now != null) {
                    result.add(reference.getId() + " TYPE_ADDED" + range);
                } else if (old != null && now == null) {
                    result.add(reference.getId() + " TYPE_REMOVED" + range);
                } else if (old != null && now != null
                        && !SchemaModel.canonical(old).equals(SchemaModel.canonical(now))) {
                    result.add(reference.getId() + " TYPE_MODIFIED" + range);
                }
            }
        }
        return result;
    }

    @NotNull
    private static Set<String> gaps(@NotNull final FixCoverage coverage) {
        final Set<String> result = new TreeSet<>();
        for (final CoverageGap gap : coverage.gaps()) {
            result.add(gap.type().getId() + " " + gap.reason() + " " + gap.sourceVersion().getVersion() + "->"
                    + gap.targetVersion().getVersion());
        }
        return result;
    }

    @NotNull
    private static List<Fix> allFixes(@NotNull final Chain chain) {
        final List<Fix> result = new ArrayList<>();
        for (int step = 0; step + 1 < chain.versions().size(); step++) {
            for (final TypeReference reference : SchemaGen.REFERENCES) {
                result.add(new Fix(reference, step));
            }
        }
        return result;
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("without fixes the gaps are exactly the added, removed and changed types of each step")
    void gapsWithoutFixesAreTheChanges(final long seed) {
        final Chain chain = chain(new SchemaGen(seed));

        final FixCoverage coverage = coverage(chain, Set.of());

        assertThat(gaps(coverage)).as("seed %d\n%s", seed, chain.text()).isEqualTo(expectedGaps(chain));
        assertThat(coverage.uncheckedTypes()).as("seed %d\n%s", seed, chain.text()).isEmpty();
        assertThat(coverage.orphanFixes()).isEmpty();
        assertThat(coverage.isFullyCovered()).isEqualTo(expectedGaps(chain).isEmpty());
        assertThat(coverage.sourceVersion()).isEqualTo(new DataVersion(10));
        assertThat(coverage.targetVersion()).isEqualTo(new DataVersion(chain.versions().size() * 10));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("adding a fix never adds a gap or an unchecked type")
    void addingFixNeverLowersCoverage(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Chain chain = chain(gen);
        final List<Fix> candidates = allFixes(chain);
        final Set<Fix> fixes = new HashSet<>();

        FixCoverage previous = coverage(chain, fixes);
        for (int round = 0; round < 6; round++) {
            final Fix added = candidates.get(gen.random().nextInt(candidates.size()));
            fixes.add(added);
            final FixCoverage next = coverage(chain, fixes);

            final String message = "seed " + seed + ", after " + added + "\n" + chain.text();
            assertThat(gaps(previous)).as(message).containsAll(gaps(next));
            assertThat(previous.uncheckedTypes()).as(message).containsAll(next.uncheckedTypes());
            assertThat(next.gapCount()).as(message).isLessThanOrEqualTo(previous.gapCount());
            if (previous.isFullyCovered()) {
                assertThat(next.isFullyCovered()).as(message).isTrue();
            }
            previous = next;
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a fix for each changed type of each step covers the whole chain")
    void fixForEachChangeCoversAll(final long seed) {
        final Chain chain = chain(new SchemaGen(seed));
        final Set<Fix> fixes = new HashSet<>();
        for (final String gap : expectedGaps(chain)) {
            final String[] parts = gap.split(" ");
            final int from = Integer.parseInt(parts[2].substring(0, parts[2].indexOf('-')));
            fixes.add(new Fix(new TypeReference(parts[0]), from / 10 - 1));
        }

        final FixCoverage coverage = coverage(chain, fixes);

        assertThat(coverage.gaps()).as("seed %d\n%s", seed, chain.text()).isEmpty();
        assertThat(coverage.isFullyCovered()).isTrue();
        assertThat(coverage.coveragePercent(fixes.size())).isEqualTo(100.0);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("another order of fields in the next version needs no fix")
    void reorderedFieldsNeedNoFix(final long seed) {
        final SchemaGen gen = new SchemaGen(seed);
        final Map<TypeReference, Node> first = gen.types();
        final Map<TypeReference, Node> second = new LinkedHashMap<>();
        first.forEach((reference, node) -> second.put(reference, gen.shuffled(node)));
        final Chain chain = new Chain(List.of(first, second));

        final FixCoverage coverage = coverage(chain, Set.of());

        assertThat(coverage.gaps()).as("seed %d\n%s", seed, chain.text()).isEmpty();
        assertThat(coverage.isFullyCovered()).isTrue();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a fix for a type that is in neither schema of its step is an orphan and changes no gap")
    void fixForAbsentTypeIsOrphan(final long seed) {
        final Chain chain = chain(new SchemaGen(seed));
        final TypeReference absent = new TypeReference("absent");

        final FixCoverage without = coverage(chain, Set.of());
        final FixCoverage with = coverage(chain, Set.of(new Fix(absent, 0)));

        assertThat(gaps(with)).isEqualTo(gaps(without));
        assertThat(with.orphanFixes()).extracting(fix -> fix.name()).containsExactly("fix_absent_0");
        assertThat(with.hasOrphanFixes()).isTrue();
    }
}
