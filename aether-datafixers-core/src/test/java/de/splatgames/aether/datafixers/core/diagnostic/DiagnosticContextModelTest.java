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


package de.splatgames.aether.datafixers.core.diagnostic;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.core.testsupport.JsonTrees;
import de.splatgames.aether.datafixers.core.testsupport.RecordingContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * Random sequences of calls on {@link DiagnosticContextImpl} against a model: logged messages with their levels and
 * filled placeholders, the lifecycle of the report (one migration, fixes one at a time, built once and cached), the
 * documented exceptions for calls in the wrong state, and {@code clear()}.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DiagnosticContextImpl against a model")
class DiagnosticContextModelTest {

    private static final int STEPS = 300;
    private static final String[] TEXTS = {"ran {}", "gap {} to {}", "plain", "{}{}", "brace {", "", "\uD83D\uDE00 {}"};
    private static final Object[] ARGS = {"x", "{}", 7, null, "a{}b", "\n"};

    @NotNull
    static LongStream seeds() {
        return LongStream.of(JsonTrees.SEEDS);
    }

    /**
     * A fix known only by its name.
     */
    private record NamedFix(@NotNull String name) implements DataFix<JsonElement> {
        @NotNull
        @Override
        public DataVersion fromVersion() {
            return new DataVersion(1);
        }

        @NotNull
        @Override
        public DataVersion toVersion() {
            return new DataVersion(2);
        }

        @NotNull
        @Override
        public Dynamic<JsonElement> apply(@NotNull final TypeReference type, @NotNull final Dynamic<JsonElement> input,
                                          @NotNull final DataFixerContext context) {
            return input;
        }
    }

    /**
     * The model of the context's state.
     */
    private static final class Model {
        private final List<String> infos = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private final List<String> all = new ArrayList<>();
        private final List<String> reportWarnings = new ArrayList<>();
        private final List<String> fixes = new ArrayList<>();
        private boolean started;
        @Nullable
        private String fixInProgress;
        @Nullable
        private MigrationReport built;

        void clear() {
            this.infos.clear();
            this.warnings.clear();
            this.all.clear();
            this.reportWarnings.clear();
            this.fixes.clear();
            this.started = false;
            this.fixInProgress = null;
            this.built = null;
        }
    }

    @NotNull
    private static Object[] args(@NotNull final SplittableRandom random) {
        final Object[] args = new Object[random.nextInt(3)];
        for (int i = 0; i < args.length; i++) {
            args[i] = ARGS[random.nextInt(ARGS.length)];
        }
        return args;
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("every call agrees with the model, and wrong calls throw the documented IllegalStateException")
    void agreesWithModel(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        final Model model = new Model();
        final TypeReference type = new TypeReference("settings");
        for (int step = 0; step < STEPS; step++) {
            final String label = "seed " + seed + " step " + step;
            switch (random.nextInt(11)) {
                case 0, 1 -> {
                    final String message = TEXTS[random.nextInt(TEXTS.length)];
                    final Object[] args = args(random);
                    context.info(message, args);
                    model.infos.add(RecordingContext.fill(message, args));
                    model.all.add(RecordingContext.fill(message, args));
                }
                case 2, 3 -> {
                    final String message = TEXTS[random.nextInt(TEXTS.length)];
                    final Object[] args = args(random);
                    context.warn(message, args);
                    model.warnings.add(RecordingContext.fill(message, args));
                    model.all.add(RecordingContext.fill(message, args));
                    if (model.built == null) {
                        model.reportWarnings.add(RecordingContext.fill(message, args));
                    }
                }
                case 4 -> {
                    if (model.built != null) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> context.reportBuilder().startMigration(type, new DataVersion(1),
                                        new DataVersion(2))).withMessage("Report already built");
                    } else if (model.started) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> context.reportBuilder().startMigration(type, new DataVersion(1),
                                        new DataVersion(2))).withMessage("Migration already started");
                    } else {
                        context.reportBuilder().startMigration(type, new DataVersion(1), new DataVersion(2));
                        model.started = true;
                    }
                }
                case 5 -> {
                    final NamedFix fix = new NamedFix("f" + step);
                    if (model.built != null) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> context.reportBuilder().startFix(fix))
                                .withMessage("Report already built");
                    } else if (!model.started) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> context.reportBuilder().startFix(fix))
                                .withMessage("Migration not started");
                    } else if (model.fixInProgress != null) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> context.reportBuilder().startFix(fix))
                                .withMessage("Fix already in progress: " + model.fixInProgress);
                    } else {
                        context.reportBuilder().startFix(fix);
                        model.fixInProgress = fix.name();
                    }
                }
                case 6 -> {
                    final NamedFix fix = new NamedFix(model.fixInProgress == null ? "none" : model.fixInProgress);
                    if (model.fixInProgress == null) {
                        assertThatIllegalStateException().as(label)
                                .isThrownBy(() -> context.reportBuilder().endFix(fix, Duration.ZERO, null))
                                .withMessage("No fix in progress");
                    } else {
                        context.reportBuilder().endFix(fix, Duration.ofMillis(step), "after");
                        model.fixes.add(model.fixInProgress);
                        model.fixInProgress = null;
                    }
                }
                case 7, 8 -> {
                    if (model.built != null) {
                        assertThat(context.getReport()).as("cached: " + label).isSameAs(model.built);
                    } else if (model.fixInProgress != null) {
                        assertThatIllegalStateException().as(label).isThrownBy(context::getReport)
                                .withMessage("Cannot build report while fix is in progress: " + model.fixInProgress);
                    } else if (!model.started) {
                        assertThatIllegalStateException().as(label).isThrownBy(context::getReport)
                                .withMessage("Migration was not started. Call startMigration() first.");
                    } else {
                        final MigrationReport report = context.getReport();
                        assertThat(report.warnings()).as("report warnings: " + label)
                                .isEqualTo(model.reportWarnings);
                        assertThat(report.fixExecutions()).extracting(FixExecution::fixName).as(label)
                                .isEqualTo(model.fixes);
                        assertThat(report.type()).isEqualTo(type);
                        assertThat(report.touchedTypes()).contains(type);
                        assertThat(report.totalDuration().isNegative()).isFalse();
                        model.built = report;
                    }
                }
                case 9 -> {
                    if (random.nextInt(4) == 0) {
                        context.clear();
                        model.clear();
                    }
                }
                default -> {
                    assertThat(context.logs()).extracting(DiagnosticContextImpl.LogEntry::formattedMessage)
                            .as(label).isEqualTo(model.all);
                    assertThat(context.infoLogs()).extracting(DiagnosticContextImpl.LogEntry::formattedMessage)
                            .as(label).isEqualTo(model.infos);
                    assertThat(context.warnLogs()).extracting(DiagnosticContextImpl.LogEntry::formattedMessage)
                            .as(label).isEqualTo(model.warnings);
                    assertThat(context.logCount()).as(label).isEqualTo(model.all.size());
                    assertThat(context.isEmpty()).as(label).isEqualTo(model.all.isEmpty());
                    final String probe = random.nextBoolean() ? "{}" : "x";
                    assertThat(context.hasLog(probe)).as(label).isEqualTo(model.all.stream()
                            .anyMatch(m -> m.contains(probe)));
                    assertThat(context.hasWarn(probe)).as(label).isEqualTo(model.warnings.stream()
                            .anyMatch(m -> m.contains(probe)));
                    assertThat(context.hasInfo(probe)).as(label).isEqualTo(model.infos.stream()
                            .anyMatch(m -> m.contains(probe)));
                }
            }
        }
    }
}
