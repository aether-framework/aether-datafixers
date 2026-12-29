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
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.testsupport.RecordingContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link DataFixerImpl}.
 */
@SuppressWarnings("NullAway") // some tests pass null on purpose
@DisplayName("DataFixerImpl")
class DataFixerImplTest {

    private static final TypeReference PLAYER = new TypeReference("player");
    private static final TypeReference WORLD = new TypeReference("world");

    private DataFixerBuilder builder;

    @BeforeEach
    void setUp() {
        this.builder = new DataFixerBuilder(new DataVersion(5));
    }

    @NotNull
    private Dynamic<JsonElement> createDynamic(@NotNull final String key, @NotNull final String value) {
        JsonObject obj = new JsonObject();
        obj.addProperty(key, value);
        return new Dynamic<>(GsonOps.INSTANCE, obj);
    }

    @NotNull
    private Dynamic<JsonElement> createDynamic(@NotNull final String key, final int value) {
        JsonObject obj = new JsonObject();
        obj.addProperty(key, value);
        return new Dynamic<>(GsonOps.INSTANCE, obj);
    }

    @Nested
    @DisplayName("Basic Operations")
    class BasicOperations {

        @Test
        @DisplayName("currentVersion() returns configured version")
        void currentVersionReturnsConfiguredVersion() {
            DataFixer fixer = builder.build();

            assertThat(fixer.currentVersion()).isEqualTo(new DataVersion(5));
        }

        @Test
        @DisplayName("update() returns input unchanged when versions are equal")
        void updateReturnsUnchangedWhenVersionsEqual() {
            DataFixer fixer = builder.build();
            Dynamic<JsonElement> input = createDynamic("name", "Alice");

            Dynamic<JsonElement> result = fixer.update(
                    PLAYER, input,
                    new DataVersion(1), new DataVersion(1)
            );

            assertThat(result).isSameAs(input);
        }

        @Test
        @DisplayName("update() returns input unchanged when no fixes registered")
        void updateReturnsUnchangedWhenNoFixes() {
            DataFixer fixer = builder.build();
            Dynamic<JsonElement> input = createDynamic("name", "Alice");

            Dynamic<JsonElement> result = fixer.update(
                    PLAYER, input,
                    new DataVersion(1), new DataVersion(3)
            );

            assertThat(result.value()).isEqualTo(input.value());
        }
    }

    @Nested
    @DisplayName("Fix Application")
    class FixApplication {

        @Test
        @DisplayName("applies single fix correctly")
        void appliesSingleFixCorrectly() {
            // Fix that renames "playerName" to "name"
            DataFix<JsonElement> renameFix = new DataFix<>() {
                @Override
                public @NotNull String name() {
                    return "rename_player_name";
                }

                @Override
                public @NotNull DataVersion fromVersion() {
                    return new DataVersion(1);
                }

                @Override
                public @NotNull DataVersion toVersion() {
                    return new DataVersion(2);
                }

                @Override
                public @NotNull Dynamic<JsonElement> apply(
                        @NotNull final TypeReference type,
                        @NotNull final Dynamic<JsonElement> input,
                        @NotNull final DataFixerContext context
                ) {
                    Dynamic<JsonElement> playerName = input.get("playerName");
                    if (playerName != null) {
                        return input.remove("playerName").set("name", playerName);
                    }
                    return input;
                }
            };

            DataFixer fixer = builder.addFix(PLAYER, renameFix).build();

            JsonObject inputObj = new JsonObject();
            inputObj.addProperty("playerName", "Alice");
            Dynamic<JsonElement> input = new Dynamic<>(GsonOps.INSTANCE, inputObj);

            Dynamic<JsonElement> result = fixer.update(
                    PLAYER, input,
                    new DataVersion(1), new DataVersion(2)
            );

            assertThat(result.get("name").asString().result()).contains("Alice");
            assertThat(result.get("playerName")).isNull();
        }

        @Test
        @DisplayName("applies multiple fixes in order")
        void appliesMultipleFixesInOrder() {
            List<String> appliedFixes = new ArrayList<>();

            DataFix<JsonElement> fix1 = createTrackingFix("fix1", 1, 2, appliedFixes);
            DataFix<JsonElement> fix2 = createTrackingFix("fix2", 2, 3, appliedFixes);
            DataFix<JsonElement> fix3 = createTrackingFix("fix3", 3, 4, appliedFixes);

            DataFixer fixer = builder
                    .addFix(PLAYER, fix1)
                    .addFix(PLAYER, fix2)
                    .addFix(PLAYER, fix3)
                    .build();

            Dynamic<JsonElement> input = createDynamic("name", "Alice");
            fixer.update(PLAYER, input, new DataVersion(1), new DataVersion(4));

            assertThat(appliedFixes).containsExactly("fix1", "fix2", "fix3");
        }

        @Test
        @DisplayName("only applies fixes for the specified type")
        void onlyAppliesFixesForSpecifiedType() {
            List<String> appliedFixes = new ArrayList<>();

            DataFix<JsonElement> playerFix = createTrackingFix("playerFix", 1, 2, appliedFixes);
            DataFix<JsonElement> worldFix = createTrackingFix("worldFix", 1, 2, appliedFixes);

            DataFixer fixer = builder
                    .addFix(PLAYER, playerFix)
                    .addFix(WORLD, worldFix)
                    .build();

            Dynamic<JsonElement> input = createDynamic("name", "Alice");
            fixer.update(PLAYER, input, new DataVersion(1), new DataVersion(2));

            assertThat(appliedFixes).containsExactly("playerFix");
        }

        @Test
        @DisplayName("only applies fixes within version range")
        void onlyAppliesFixesWithinVersionRange() {
            List<String> appliedFixes = new ArrayList<>();

            DataFix<JsonElement> fix1 = createTrackingFix("fix1", 1, 2, appliedFixes);
            DataFix<JsonElement> fix2 = createTrackingFix("fix2", 2, 3, appliedFixes);
            DataFix<JsonElement> fix3 = createTrackingFix("fix3", 3, 4, appliedFixes);
            DataFix<JsonElement> fix4 = createTrackingFix("fix4", 4, 5, appliedFixes);

            DataFixer fixer = builder
                    .addFix(PLAYER, fix1)
                    .addFix(PLAYER, fix2)
                    .addFix(PLAYER, fix3)
                    .addFix(PLAYER, fix4)
                    .build();

            Dynamic<JsonElement> input = createDynamic("name", "Alice");
            fixer.update(PLAYER, input, new DataVersion(2), new DataVersion(4));

            assertThat(appliedFixes).containsExactly("fix2", "fix3");
        }

        @NotNull
        private DataFix<JsonElement> createTrackingFix(@NotNull final String name, final int from, final int to,
                                                       @NotNull final List<String> tracker) {
            return new DataFix<>() {
                @Override
                public @NotNull String name() {
                    return name;
                }

                @Override
                public @NotNull DataVersion fromVersion() {
                    return new DataVersion(from);
                }

                @Override
                public @NotNull DataVersion toVersion() {
                    return new DataVersion(to);
                }

                @Override
                public @NotNull Dynamic<JsonElement> apply(
                        @NotNull final TypeReference type,
                        @NotNull final Dynamic<JsonElement> input,
                        @NotNull final DataFixerContext context
                ) {
                    tracker.add(name);
                    return input;
                }
            };
        }
    }

    @Nested
    @DisplayName("Error Handling")
    class ErrorHandling {

        @Test
        @DisplayName("throws FixException when fix throws exception")
        void throwsFixExceptionWhenFixThrows() {
            DataFix<JsonElement> failingFix = new DataFix<>() {
                @Override
                public @NotNull String name() {
                    return "failing_fix";
                }

                @Override
                public @NotNull DataVersion fromVersion() {
                    return new DataVersion(1);
                }

                @Override
                public @NotNull DataVersion toVersion() {
                    return new DataVersion(2);
                }

                @Override
                public @NotNull Dynamic<JsonElement> apply(
                        @NotNull final TypeReference type,
                        @NotNull final Dynamic<JsonElement> input,
                        @NotNull final DataFixerContext context
                ) {
                    throw new RuntimeException("Intentional failure");
                }
            };

            DataFixer fixer = builder.addFix(PLAYER, failingFix).build();
            Dynamic<JsonElement> input = createDynamic("name", "Alice");

            assertThatThrownBy(() -> fixer.update(
                    PLAYER, input,
                    new DataVersion(1), new DataVersion(2)
            ))
                    .isInstanceOf(FixException.class)
                    .hasMessageContaining("failing_fix")
                    .hasMessageContaining("Intentional failure");
        }

        @Test
        @DisplayName("throws IllegalArgumentException when fromVersion > toVersion")
        void throwsWhenFromVersionGreaterThanToVersion() {
            DataFixer fixer = builder.build();
            Dynamic<JsonElement> input = createDynamic("name", "Alice");

            assertThatThrownBy(() -> fixer.update(
                    PLAYER, input,
                    new DataVersion(3), new DataVersion(1)
            ))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("throws IllegalArgumentException when toVersion > currentVersion")
        void throwsWhenToVersionGreaterThanCurrentVersion() {
            DataFixer fixer = builder.build();
            Dynamic<JsonElement> input = createDynamic("name", "Alice");

            assertThatThrownBy(() -> fixer.update(
                    PLAYER, input,
                    new DataVersion(1), new DataVersion(10)
            ))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("Context Integration")
    class ContextIntegration {

        @Test
        @DisplayName("passes context to fixes")
        void passesContextToFixes() {
            List<String> loggedMessages = new ArrayList<>();
            DataFixerContext testContext = new DataFixerContext() {
                @Override
                public void info(@NotNull final String message, @Nullable final Object... args) {
                    loggedMessages.add(String.format(message, args));
                }

                @Override
                public void warn(@NotNull final String message, @Nullable final Object... args) {
                    loggedMessages.add("WARN: " + String.format(message, args));
                }
            };

            DataFix<JsonElement> loggingFix = new DataFix<>() {
                @Override
                public @NotNull String name() {
                    return "logging_fix";
                }

                @Override
                public @NotNull DataVersion fromVersion() {
                    return new DataVersion(1);
                }

                @Override
                public @NotNull DataVersion toVersion() {
                    return new DataVersion(2);
                }

                @Override
                public @NotNull Dynamic<JsonElement> apply(
                        @NotNull final TypeReference type,
                        @NotNull final Dynamic<JsonElement> input,
                        @NotNull final DataFixerContext context
                ) {
                    context.info("Processing %s data", type.getId());
                    return input;
                }
            };

            DataFixer fixer = builder
                    .withDefaultContext(testContext)
                    .addFix(PLAYER, loggingFix)
                    .build();

            Dynamic<JsonElement> input = createDynamic("name", "Alice");
            fixer.update(PLAYER, input, new DataVersion(1), new DataVersion(2));

            assertThat(loggedMessages).contains("Processing player data");
        }
    }

    /**
     * A fix from a function, for the tests below.
     */
    @NotNull
    private static DataFix<JsonElement> fix(@NotNull final String name, final int from, final int to,
                                            @NotNull final UnaryOperator<Dynamic<JsonElement>> change) {
        return new DataFix<>() {
            @Override
            public @NotNull String name() {
                return name;
            }

            @Override
            public @NotNull DataVersion fromVersion() {
                return new DataVersion(from);
            }

            @Override
            public @NotNull DataVersion toVersion() {
                return new DataVersion(to);
            }

            @Override
            public @NotNull Dynamic<JsonElement> apply(@NotNull final TypeReference type,
                                                       @NotNull final Dynamic<JsonElement> input,
                                                       @NotNull final DataFixerContext context) {
                return change.apply(input);
            }
        };
    }

    @Nested
    @DisplayName("Argument checks")
    @SuppressWarnings("NullAway") // passes null on purpose
    class ArgumentChecks {

        @Test
        @DisplayName("the constructor names each null argument")
        void constructorRejectsNull() {
            final DataFixRegistry registry = new DataFixRegistry();
            assertAll(
                    () -> assertThatNullPointerException()
                            .isThrownBy(() -> new DataFixerImpl(null, registry, new RecordingContext()))
                            .withMessage("currentVersion must not be null"),
                    () -> assertThatNullPointerException()
                            .isThrownBy(() -> new DataFixerImpl(new DataVersion(1), null, new RecordingContext()))
                            .withMessage("registry must not be null"),
                    () -> assertThatNullPointerException()
                            .isThrownBy(() -> new DataFixerImpl(new DataVersion(1), registry, null))
                            .withMessage("defaultContext must not be null"));
        }

        @Test
        @DisplayName("update names each null argument, with and without a context")
        void updateRejectsNull() {
            final DataFixer fixer = DataFixerImplTest.this.builder.build();
            final Dynamic<JsonElement> input = createDynamic("a", 1);
            final DataVersion one = new DataVersion(1);
            assertAll(
                    () -> assertThatNullPointerException().isThrownBy(() -> fixer.update(null, input, one, one))
                            .withMessage("type must not be null"),
                    () -> assertThatNullPointerException().isThrownBy(() -> fixer.update(PLAYER, null, one, one))
                            .withMessage("input must not be null"),
                    () -> assertThatNullPointerException().isThrownBy(() -> fixer.update(PLAYER, input, null, one))
                            .withMessage("fromVersion must not be null"),
                    () -> assertThatNullPointerException().isThrownBy(() -> fixer.update(PLAYER, input, one, null))
                            .withMessage("toVersion must not be null"),
                    () -> assertThatNullPointerException()
                            .isThrownBy(() -> fixer.update(PLAYER, input, one, one, null))
                            .withMessage("ctx must not be null"));
        }

        @Test
        @DisplayName("the version checks come before any fix runs, also for an unknown type")
        void versionChecksComeFirst() {
            final List<String> ran = new ArrayList<>();
            final DataFixer fixer = DataFixerImplTest.this.builder
                    .addFix(PLAYER, fix("f", 1, 2, d -> {
                        ran.add("f");
                        return d;
                    }))
                    .build();
            final Dynamic<JsonElement> input = createDynamic("a", 1);
            assertAll(
                    () -> assertThatThrownBy(() -> fixer.update(PLAYER, input, new DataVersion(3), new DataVersion(1)))
                            .isInstanceOf(IllegalArgumentException.class),
                    () -> assertThatThrownBy(() -> fixer.update(WORLD, input, new DataVersion(1), new DataVersion(6)))
                            .isInstanceOf(IllegalArgumentException.class)
                            .hasMessage("toVersion must be <= currentVersion"),
                    () -> assertThat(ran).isEmpty());
        }
    }

    @Nested
    @DisplayName("Failing fixes")
    class FailingFixes {

        @Test
        @DisplayName("a fix that returns null ends with a FixException that names the fix and its versions")
        void nullResult() {
            final DataFixer fixer = DataFixerImplTest.this.builder.addFix(PLAYER, fix("font-size", 1, 2, d -> null))
                    .build();

            assertThatThrownBy(() -> fixer.update(PLAYER, createDynamic("a", 1), new DataVersion(1),
                    new DataVersion(2), new RecordingContext()))
                    .isInstanceOfSatisfying(FixException.class, e -> assertAll(
                            () -> assertThat(e.getMessage()).startsWith(
                                    "Fix 'font-size' failed: Fix 'font-size' returned null"),
                            () -> assertThat(e.getFixName()).isEqualTo("font-size"),
                            () -> assertThat(e.getFromVersion()).isEqualTo(new DataVersion(1)),
                            () -> assertThat(e.getToVersion()).isEqualTo(new DataVersion(2)),
                            () -> assertThat(e.getTypeReference()).isEqualTo(PLAYER)));
        }

        @Test
        @DisplayName("an Error passes through as it is, and the later fixes do not run")
        void errorPassesThrough() {
            final OutOfMemoryError error = new OutOfMemoryError("test");
            final List<String> ran = new ArrayList<>();
            final DataFixer fixer = DataFixerImplTest.this.builder
                    .addFix(PLAYER, fix("boom", 1, 2, d -> {
                        throw error;
                    }))
                    .addFix(PLAYER, fix("later", 2, 3, d -> {
                        ran.add("later");
                        return d;
                    }))
                    .build();

            assertThatThrownBy(() -> fixer.update(PLAYER, createDynamic("a", 1), new DataVersion(1),
                    new DataVersion(3), new RecordingContext())).isSameAs(error);
            assertThat(ran).isEmpty();
        }

        @Test
        @DisplayName("a FixException of a fix passes through unwrapped")
        void fixExceptionPassesThrough() {
            final FixException own = new FixException("own");
            final DataFixer fixer = DataFixerImplTest.this.builder.addFix(PLAYER, fix("own", 1, 2, d -> {
                throw own;
            })).build();

            assertThatThrownBy(() -> fixer.update(PLAYER, createDynamic("a", 1), new DataVersion(1),
                    new DataVersion(2), new RecordingContext())).isSameAs(own);
        }

        @Test
        @DisplayName("after a failure the diagnostic report can still be read and lists the failed fix")
        void reportAfterFailure() {
            final DataFixer fixer = DataFixerImplTest.this.builder
                    .addFix(PLAYER, fix("first", 1, 2, d -> d))
                    .addFix(PLAYER, fix("broken", 2, 3, d -> {
                        throw new IllegalStateException("broken data");
                    }))
                    .build();
            final DiagnosticContext context = DiagnosticContext.create(
                    DiagnosticOptions.builder().captureSnapshots(true).build());

            assertThatThrownBy(() -> fixer.update(PLAYER, createDynamic("a", 1), new DataVersion(1),
                    new DataVersion(3), context)).isInstanceOf(FixException.class)
                    .hasMessage("Fix 'broken' failed: broken data");
            final MigrationReport report = context.getReport();

            assertAll(
                    () -> assertThat(report.fixExecutions()).extracting(FixExecution::fixName)
                            .containsExactly("first", "broken"),
                    () -> assertThat(report.fixExecutions().get(1).afterSnapshotOpt()).isEmpty(),
                    () -> assertThat(report.fixExecutions().get(0).afterSnapshotOpt()).isPresent());
        }
    }

    @Nested
    @DisplayName("Snapshots")
    class Snapshots {

        @NotNull
        private MigrationReport migrate(@NotNull final JsonElement data, @NotNull final DiagnosticOptions options) {
            final DataFixer fixer = new DataFixerBuilder(new DataVersion(5)).addFix(PLAYER, fix("same", 1, 2, d -> d))
                    .build();
            final DiagnosticContext context = DiagnosticContext.create(options);
            fixer.update(PLAYER, new Dynamic<>(GsonOps.INSTANCE, data), new DataVersion(1), new DataVersion(2),
                    context);
            return context.getReport();
        }

        @Test
        @DisplayName("a pretty snapshot puts every entry on its own line and escapes control characters")
        void prettySnapshot() {
            final JsonObject data = new JsonObject();
            final JsonArray list = new JsonArray();
            list.add(1);
            list.add("x\n\"q\"\t\u0001");
            data.add("a", list);
            data.add("b", new JsonObject());
            data.add("c", new JsonArray());
            data.add("d", JsonNull.INSTANCE);

            final MigrationReport report = this.migrate(data, DiagnosticOptions.builder().captureSnapshots(true)
                    .prettyPrintSnapshots(true).maxSnapshotLength(0).build());

            assertThat(report.inputSnapshot()).contains("""
                    {
                      "a": [
                        1,
                        "x\\n\\"q\\"\\t\\u0001"
                      ],
                      "b": {},
                      "c": [],
                      "d": null
                    }""");
            assertThat(report.outputSnapshot()).isEqualTo(report.inputSnapshot());
        }

        @Test
        @DisplayName("a long snapshot is cut at the limit and marked as truncated")
        void truncated() {
            final JsonPrimitive text = new JsonPrimitive("abcdefghij");

            final MigrationReport report = this.migrate(text, DiagnosticOptions.builder().captureSnapshots(true)
                    .prettyPrintSnapshots(true).maxSnapshotLength(4).build());

            assertThat(report.inputSnapshot()).contains("\"abc... (truncated)");
        }

        @Test
        @DisplayName("a snapshot at exactly the limit is not truncated")
        void exactlyAtTheLimit() {
            final MigrationReport report = this.migrate(new JsonPrimitive("ab"), DiagnosticOptions.builder()
                    .captureSnapshots(true).prettyPrintSnapshots(true).maxSnapshotLength(4).build());

            assertThat(report.inputSnapshot()).contains("\"ab\"");
        }

        @Test
        @DisplayName("with maxSnapshotLength 0, a text held in many places ends the snapshot after 1048576 characters")
        void zeroMeansTheLargestLength() {
            final JsonPrimitive text = new JsonPrimitive("x".repeat(1000));
            final JsonArray data = new JsonArray();
            for (int i = 0; i < 3_000; i++) {
                data.add(text);
            }

            for (final boolean pretty : new boolean[]{true, false}) {
                final MigrationReport report = this.migrate(data, DiagnosticOptions.builder().captureSnapshots(true)
                        .prettyPrintSnapshots(pretty).maxSnapshotLength(0).build());

                assertThat(report.inputSnapshot()).as("pretty " + pretty).hasValueSatisfying(snapshot ->
                        assertThat(snapshot).hasSize(1_048_576 + "... (truncated)".length())
                                .endsWith("xxx... (truncated)"));
            }
        }

        @Test
        @DisplayName("a cut never splits a surrogate pair, so the snapshot stays valid text")
        void cutKeepsSurrogatePairs() {
            final JsonPrimitive emoji = new JsonPrimitive("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00");

            for (final boolean pretty : new boolean[]{true, false}) {
                final MigrationReport report = this.migrate(emoji, DiagnosticOptions.builder().captureSnapshots(true)
                        .prettyPrintSnapshots(pretty).maxSnapshotLength(4).build());

                assertThat(report.inputSnapshot()).as("pretty " + pretty).contains("\"\uD83D\uDE00... (truncated)");
            }
        }
    }
}
