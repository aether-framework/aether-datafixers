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


package de.splatgames.aether.datafixers.core.fix;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.testsupport.JsonTrees;
import de.splatgames.aether.datafixers.core.testsupport.RecordingContext;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Builds fixers from random sets of fixes and versions and checks them against the documented choice of fixes: every
 * fix of the type that lies between the data version and the target runs, lowest start version first, fixes with the
 * same start in the order of registration. The warnings about uncovered versions are compared with a model that
 * works on single version steps. A failure names the seed and the case.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DataFixer with random chains of fixes")
class DataFixerChainPropertyTest {

    private static final int CASES = 120;
    private static final int CURRENT = 10;
    private static final TypeReference TYPE = new TypeReference("settings");
    private static final TypeReference OTHER = new TypeReference("other");

    @NotNull
    static LongStream seeds() {
        return LongStream.of(JsonTrees.SEEDS);
    }

    /**
     * A fix that appends its name to the list {@code trail} of the data.
     */
    private record TrailFix(@NotNull String name, @NotNull DataVersion fromVersion, @NotNull DataVersion toVersion)
            implements DataFix<JsonElement> {

        @NotNull
        @Override
        public Dynamic<JsonElement> apply(@NotNull final TypeReference type,
                                          @NotNull final Dynamic<JsonElement> input,
                                          @NotNull final DataFixerContext context) {
            final JsonObject copy = input.value().getAsJsonObject().deepCopy();
            final JsonArray trail = copy.has("trail") ? copy.getAsJsonArray("trail") : new JsonArray();
            trail.add(this.name);
            copy.add("trail", trail);
            return new Dynamic<>(input.ops(), copy);
        }

        int from() {
            return this.fromVersion.getVersion();
        }

        int to() {
            return this.toVersion.getVersion();
        }
    }

    /**
     * A random setup: fixes of the migrated type and of another type, in the order of registration.
     */
    private record Setup(@NotNull List<TrailFix> fixes, @NotNull List<TrailFix> others) {

        @NotNull
        DataFixer build() {
            final DataFixerBuilder builder = new DataFixerBuilder(new DataVersion(CURRENT));
            this.fixes.forEach(fix -> builder.addFix(TYPE, fix));
            this.others.forEach(fix -> builder.addFix(OTHER, fix));
            return builder.build();
        }

        /**
         * The fixes in the order the documentation gives: by start version, then by registration.
         */
        @NotNull
        List<TrailFix> sorted() {
            return this.fixes.stream().sorted(Comparator.comparingInt(TrailFix::from)).toList();
        }

        @NotNull
        List<String> running(final int from, final int to) {
            if (from == to) {
                return List.of(); // data at the target comes back unchanged
            }
            return this.sorted().stream().filter(fix -> fix.from() >= from && fix.to() <= to)
                    .map(TrailFix::name).toList();
        }
    }

    @NotNull
    private static Setup setup(@NotNull final SplittableRandom random) {
        final List<TrailFix> fixes = new ArrayList<>();
        final List<TrailFix> others = new ArrayList<>();
        final boolean chain = random.nextBoolean();
        if (chain) {
            // A chain of steps with random holes, the usual shape of a real setup
            for (int v = 0; v < CURRENT; v++) {
                if (random.nextInt(5) > 0) {
                    fixes.add(fix("f" + v, v, v + 1));
                }
            }
        }
        final int count = random.nextInt(chain ? 3 : 7);
        for (int i = 0; i < count; i++) {
            final int a = random.nextInt(CURRENT + 1);
            final int b = random.nextInt(CURRENT + 1);
            fixes.add(fix("r" + i, Math.min(a, b), Math.max(a, b)));
        }
        final int otherCount = random.nextInt(4);
        for (int i = 0; i < otherCount; i++) {
            final int a = random.nextInt(CURRENT + 1);
            final int b = random.nextInt(CURRENT + 1);
            others.add(fix("o" + i, Math.min(a, b), Math.max(a, b)));
        }
        return new Setup(fixes, others);
    }

    @NotNull
    private static TrailFix fix(@NotNull final String name, final int from, final int to) {
        return new TrailFix(name + "(" + from + "->" + to + ")", new DataVersion(from), new DataVersion(to));
    }

    /**
     * The documented warnings about versions no running fix covers, computed step by step: a step from v to v+1 is
     * covered if a running fix contains it. Each run of uncovered steps is a gap. If a fix of the type that did not
     * run overlaps the gap, one warning names the skipped fixes; otherwise every part of the gap that no fix of
     * another type covers gets a warning that a fix may be missing.
     */
    @NotNull
    private static List<String> expectedWarnings(@NotNull final Setup setup, final int from, final int to) {
        final List<String> warnings = new ArrayList<>();
        if (setup.fixes().isEmpty() || from == to) {
            return warnings;
        }
        final List<TrailFix> sorted = setup.sorted();
        final List<TrailFix> running = sorted.stream().filter(f -> f.from() >= from && f.to() <= to).toList();
        final String prefix = "Migration of type 'settings' from version " + from + " to version " + to + ": ";
        for (final int[] gap : runs(from, to, step -> running.stream().anyMatch(f -> f.from() <= step
                && f.to() > step))) {
            final List<TrailFix> skipped = sorted.stream()
                    .filter(f -> !running.contains(f) && f.from() < gap[1] && f.to() > gap[0]).toList();
            if (!skipped.isEmpty()) {
                warnings.add(prefix + "no fix ran for the part from version " + gap[0] + " to version " + gap[1]
                        + ". Skipped, because they do not lie completely between the version of the data and the"
                        + " target version: " + skipped.stream()
                        .map(f -> "'" + f.name() + "' (" + f.from() + " -> " + f.to() + ")")
                        .collect(Collectors.joining(", ")));
                continue;
            }
            for (final int[] missing : runs(gap[0], gap[1], step -> setup.others().stream()
                    .anyMatch(f -> f.from() <= step && f.to() > step))) {
                warnings.add(prefix + "no fix is registered for the part from version " + missing[0] + " to version "
                        + missing[1] + ". A fix is missing if this type of data changed there");
            }
        }
        return warnings;
    }

    @FunctionalInterface
    private interface StepTest {
        boolean covered(final int step);
    }

    /**
     * Returns the maximal runs of uncovered steps between two versions as pairs of versions.
     */
    @NotNull
    private static List<int[]> runs(final int from, final int to, @NotNull final StepTest test) {
        final List<int[]> result = new ArrayList<>();
        int start = -1;
        for (int step = from; step < to; step++) {
            if (!test.covered(step)) {
                if (start < 0) {
                    start = step;
                }
            } else if (start >= 0) {
                result.add(new int[]{start, step});
                start = -1;
            }
        }
        if (start >= 0) {
            result.add(new int[]{start, to});
        }
        return result;
    }

    @NotNull
    private static JsonObject data(@NotNull final SplittableRandom random) {
        final JsonObject data = JsonTrees.object(random);
        data.remove("trail");
        return data;
    }

    @NotNull
    private static List<String> trail(@NotNull final Dynamic<JsonElement> result) {
        final JsonElement trail = result.value().getAsJsonObject().get("trail");
        final List<String> names = new ArrayList<>();
        if (trail != null) {
            trail.getAsJsonArray().forEach(name -> names.add(name.getAsString()));
        }
        return names;
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("runs exactly the fixes between the versions, in the documented order, and warns about gaps")
    void runsTheDocumentedFixes(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Setup setup = setup(random);
            final DataFixer fixer = setup.build();
            final int a = random.nextInt(CURRENT + 1);
            final int b = random.nextInt(CURRENT + 1);
            final int from = Math.min(a, b);
            final int to = Math.max(a, b);
            final JsonObject input = data(random);
            final String before = input.toString();
            final String label = "seed " + seed + " case " + i + ", " + from + " -> " + to + ", fixes "
                    + setup.fixes() + ", others " + setup.others();

            final RecordingContext context = new RecordingContext();
            final Dynamic<JsonElement> result = fixer.update(TYPE, new Dynamic<>(GsonOps.INSTANCE, input),
                    new DataVersion(from), new DataVersion(to), context);

            assertThat(trail(result)).as("fixes that ran: " + label).isEqualTo(setup.running(from, to));
            assertThat(context.warnings()).as("warnings: " + label).isEqualTo(expectedWarnings(setup, from, to));
            assertThat(input.toString()).as("input untouched: " + label).isEqualTo(before);
            final JsonObject rest = result.value().getAsJsonObject().deepCopy();
            rest.remove("trail");
            assertThat(rest.toString()).as("other fields kept: " + label).isEqualTo(before);
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("gives the same result and warnings for the same call, and returns data at the target unchanged")
    void deterministicAndIdentityAtTarget(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Setup setup = setup(random);
            final DataFixer fixer = setup.build();
            final int from = random.nextInt(CURRENT + 1);
            final int to = from + random.nextInt(CURRENT + 1 - from);
            final Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, data(random));
            final String label = "seed " + seed + " case " + i + " fixes " + setup.fixes();

            final RecordingContext first = new RecordingContext();
            final RecordingContext second = new RecordingContext();
            final Dynamic<JsonElement> one = fixer.update(TYPE, input, new DataVersion(from), new DataVersion(to),
                    first);
            final Dynamic<JsonElement> two = fixer.update(TYPE, input, new DataVersion(from), new DataVersion(to),
                    second);
            assertThat(two.value()).as(label).isEqualTo(one.value());
            assertThat(second.warnings()).as(label).isEqualTo(first.warnings());

            final RecordingContext same = new RecordingContext();
            final Dynamic<JsonElement> current = fixer.update(TYPE, input, new DataVersion(to), new DataVersion(to),
                    same);
            assertThat(current).as("data at the target: " + label).isSameAs(input);
            assertThat(same.warnings()).as("no warning at the target: " + label).isEmpty();
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("two calls that meet at a version run the same fixes as one call, if no fix spans that version")
    void splittingAtAFixBoundaryChangesNothing(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Setup setup = setup(random);
            final DataFixer fixer = setup.build();
            final int from = random.nextInt(CURRENT + 1);
            final int to = from + random.nextInt(CURRENT + 1 - from);
            final int middle = from + random.nextInt(to - from + 1);
            final boolean spanned = setup.fixes().stream().anyMatch(f -> f.from() >= from && f.to() <= to
                    && (f.from() < middle && f.to() > middle || f.from() == middle && f.to() == middle));
            if (spanned) {
                continue;
            }
            final Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, data(random));
            final DataFixerContext quiet = new RecordingContext();

            final Dynamic<JsonElement> direct = fixer.update(TYPE, input, new DataVersion(from), new DataVersion(to),
                    quiet);
            final Dynamic<JsonElement> stepped = fixer.update(TYPE,
                    fixer.update(TYPE, input, new DataVersion(from), new DataVersion(middle), quiet),
                    new DataVersion(middle), new DataVersion(to), quiet);

            assertThat(trail(stepped)).as("seed " + seed + " case " + i + " " + from + " -> " + middle + " -> " + to
                    + " fixes " + setup.fixes()).isEqualTo(trail(direct));
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a diagnostic report lists the fixes that ran and the same warnings")
    void reportListsTheFixesThatRan(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES / 4; i++) {
            final Setup setup = setup(random);
            final DataFixer fixer = setup.build();
            final int from = random.nextInt(CURRENT + 1);
            final int to = from + random.nextInt(CURRENT + 1 - from);
            final String label = "seed " + seed + " case " + i + " " + from + " -> " + to + " fixes "
                    + setup.fixes();
            final DiagnosticContext context = DiagnosticContext.create(DiagnosticOptions.minimal());

            fixer.update(TYPE, new Dynamic<>(GsonOps.INSTANCE, data(random)), new DataVersion(from),
                    new DataVersion(to), context);
            final MigrationReport report = context.getReport();

            assertThat(report.fixExecutions()).extracting(FixExecution::fixName).as(label)
                    .isEqualTo(setup.running(from, to));
            assertThat(report.warnings()).as(label).isEqualTo(expectedWarnings(setup, from, to));
            assertThat(report.fromVersion().getVersion()).isEqualTo(from);
            assertThat(report.toVersion().getVersion()).isEqualTo(to);
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("rejects a target below the data version and a target above the current version")
    void rejectsVersionsOutsideTheLine(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final DataFixer fixer = setup(random).build();
        final Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive(1));
        for (int i = 0; i < 20; i++) {
            final int to = random.nextInt(CURRENT);
            final int from = to + 1 + random.nextInt(CURRENT - to);
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> fixer.update(TYPE, input, new DataVersion(from), new DataVersion(to)))
                    .withMessageContaining("fromVersion must be <= toVersion");
            final int above = CURRENT + 1 + random.nextInt(5);
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> fixer.update(TYPE, input, new DataVersion(0), new DataVersion(above)))
                    .withMessageContaining("toVersion must be <= currentVersion");
        }
    }
}
