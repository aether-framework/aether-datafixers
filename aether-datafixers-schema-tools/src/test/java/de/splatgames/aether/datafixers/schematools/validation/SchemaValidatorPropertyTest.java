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

package de.splatgames.aether.datafixers.schematools.validation;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.schematools.analysis.FixCoverage;
import de.splatgames.aether.datafixers.schematools.analysis.MigrationAnalyzer;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaGen;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel;
import de.splatgames.aether.datafixers.schematools.testsupport.SchemaModel.Node;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Properties of {@link SchemaValidator} on generated schema chains: the coverage check reports one
 * {@code COVERAGE_MISSING_FIX} per gap of the analyzer at the step as location, and the name check reports exactly
 * the declared field names that break the rules.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SchemaValidator on generated schema chains")
class SchemaValidatorPropertyTest {

    private static final Pattern RELAXED_FIELD = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*$");

    @NotNull
    static LongStream seeds() {
        return SchemaGen.seeds(100);
    }

    @NotNull
    private static List<Map<TypeReference, Node>> chain(@NotNull final SchemaGen gen) {
        final List<Map<TypeReference, Node>> versions = new ArrayList<>();
        versions.add(gen.types());
        final int count = 2 + gen.random().nextInt(2);
        while (versions.size() < count) {
            versions.add(gen.mutated(versions.get(versions.size() - 1)));
        }
        return versions;
    }

    @NotNull
    private static DataFixerBootstrap bootstrap(@NotNull final List<Map<TypeReference, Node>> versions) {
        return new DataFixerBootstrap() {
            @Override
            public void registerSchemas(@NotNull final SchemaRegistry schemas) {
                for (int index = 0; index < versions.size(); index++) {
                    schemas.register(SchemaModel.schema((index + 1) * 10, versions.get(index)));
                }
            }

            @Override
            public void registerFixes(@NotNull final FixRegistrar fixes) {
                // No fixes: every change is a gap
            }
        };
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("each gap of the analyzer is one warning COVERAGE_MISSING_FIX located at its step")
    void missingFixWarningsMatchGaps(final long seed) {
        final List<Map<TypeReference, Node>> versions = chain(new SchemaGen(seed));
        final FixCoverage coverage = MigrationAnalyzer.forBootstrap(bootstrap(versions))
                .from(10).to(versions.size() * 10).analyzeCoverage();

        final ValidationResult result = SchemaValidator.forBootstrap(bootstrap(versions))
                .validateFixCoverage().validate();

        final Set<String> expected = new TreeSet<>();
        coverage.gaps().forEach(gap -> expected.add("v" + gap.sourceVersion().getVersion() + " -> v"
                + gap.targetVersion().getVersion() + " " + gap.type().getId() + " " + gap.reason()));
        final Set<String> actual = new TreeSet<>();
        result.byCode("COVERAGE_MISSING_FIX").forEach(issue -> actual.add(issue.location().orElse("?") + " "
                + issue.context().get("type") + " " + issue.context().get("reason")));
        assertThat(actual).as("seed %d", seed).isEqualTo(expected);
        assertThat(result.byCode("COVERAGE_MISSING_FIX")).hasSize(coverage.gapCount())
                .allSatisfy(issue -> assertThat(issue.isWarning()).isTrue());
        assertThat(result.isValid()).as("missing fixes are warnings, not errors").isTrue();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("RELAXED reports exactly the declared field names that are not ASCII letters, digits and underscores")
    void relaxedReportsExactlyBadFieldNames(final long seed) {
        final List<Map<TypeReference, Node>> versions = chain(new SchemaGen(seed));
        final Set<String> expected = new TreeSet<>();
        for (final Map<TypeReference, Node> types : versions) {
            for (final Node node : types.values()) {
                for (final String entry : SchemaModel.expectedFields(node)) {
                    final String name = entry.substring(entry.startsWith("?") ? 1 : 0, entry.indexOf(" (path: "));
                    if (!RELAXED_FIELD.matcher(name).matches()) {
                        expected.add(name);
                    }
                }
            }
        }

        final ValidationResult result = SchemaValidator.forBootstrap(bootstrap(versions))
                .validateConventions().withConventions(ConventionRules.RELAXED).validate();

        final Set<String> actual = new TreeSet<>();
        result.byCode("CONVENTION_FIELD_NAME").forEach(issue -> actual.add(String.valueOf(
                issue.context().get("fieldName"))));
        assertThat(actual).as("seed %d", seed).isEqualTo(expected);
        assertThat(result.byCode("CONVENTION_TYPE_NAME")).isEmpty();
        assertThat(result.byCode("CONVENTION_FIELD_NAME")).allSatisfy(issue -> assertThat(issue.isWarning()).isTrue());
    }
}
