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

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.diagnostic.DiagnosticContextImpl;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the warnings about parts of a migration that no fix covers.
 */
@DisplayName("Warnings about versions without a matching fix")
class MigrationWarningsTest {

    private static final TypeReference PLAYER = new TypeReference("player");
    private static final TypeReference WORLD = new TypeReference("world");

    @Nested
    @DisplayName("are reported")
    class Reported {

        @Test
        @DisplayName("for a missing step in the middle, and the other fixes still run")
        void missingStepInTheMiddle() {
            final DataFixer fixer = builder(4).addFix(PLAYER, fix("a", 1, 2)).addFix(PLAYER, fix("c", 3, 4)).build();

            final DiagnosticContextImpl context = migrate(fixer, PLAYER, 1, 4);

            assertThat(context.getReport().warnings()).containsExactly(
                    "Migration of type 'player' from version 1 to version 4: no fix is registered for the part from "
                            + "version 2 to version 3. A fix is missing if this type of data changed there");
            assertThat(context.warnLogs()).hasSize(1);
            assertThat(context.getReport().fixCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("for a missing first and a missing last step")
        void missingFirstAndLastStep() {
            final DataFixer fixer = builder(4).addFix(PLAYER, fix("b", 2, 3)).build();

            assertThat(warnings(fixer, PLAYER, 1, 4)).hasSize(2)
                    .anyMatch(warning -> warning.contains("the part from version 1 to version 2"))
                    .anyMatch(warning -> warning.contains("the part from version 3 to version 4"));
        }

        @Test
        @DisplayName("for a fix that leads past the target")
        void fixPastTheTarget() {
            final DataFixer fixer = builder(3).addFix(PLAYER, fix("long", 1, 3)).build();

            final DiagnosticContextImpl context = migrate(fixer, PLAYER, 1, 2);

            assertThat(context.getReport().fixCount()).isZero();
            assertThat(context.getReport().warnings()).singleElement().asString()
                    .contains("from version 1 to version 2", "Skipped", "'long' (1 -> 3)");
        }

        @Test
        @DisplayName("for data at a version between two registered ones")
        void dataBetweenTwoVersions() {
            final DataFixer fixer = builder(30)
                    .addFix(PLAYER, fix("rename", 10, 20)).addFix(PLAYER, fix("group", 20, 30)).build();

            assertThat(warnings(fixer, PLAYER, 15, 30)).singleElement().asString()
                    .contains("the part from version 15 to version 20", "'rename' (10 -> 20)")
                    .doesNotContain("group");
        }

        @Test
        @DisplayName("for a skipped fix even if a fix of another type covers the same versions")
        void skippedFixIsNotHiddenByAnotherType() {
            final DataFixer fixer = builder(20)
                    .addFix(PLAYER, fix("rename", 10, 20)).addFix(WORLD, fix("world", 10, 20)).build();

            assertThat(warnings(fixer, PLAYER, 15, 20)).hasSize(1);
        }

        @Test
        @DisplayName("only for the versions that fixes of other types leave open")
        void onlyThePartThatNobodyCovers() {
            final DataFixer fixer = builder(5)
                    .addFix(PLAYER, fix("a", 1, 2)).addFix(WORLD, fix("w", 2, 3)).addFix(PLAYER, fix("d", 4, 5)).build();

            assertThat(warnings(fixer, PLAYER, 1, 5)).singleElement().asString()
                    .contains("the part from version 3 to version 4");
        }

        @Test
        @DisplayName("through the default context if the caller passes none")
        void defaultContext() {
            final List<String> warnings = new ArrayList<>();
            final DataFixer fixer = builder(3).addFix(PLAYER, fix("b", 2, 3))
                    .withDefaultContext(new DataFixerContext() {
                        @Override
                        public void info(@NotNull final String message, final Object... args) {
                        }

                        @Override
                        public void warn(@NotNull final String message, final Object... args) {
                            warnings.add(message);
                        }
                    }).build();

            fixer.update(PLAYER, json("{}"), new DataVersion(1), new DataVersion(3));

            assertThat(warnings).hasSize(1);
        }

        @Test
        @DisplayName("also in a report without snapshots and rule details")
        void minimalOptions() {
            final DataFixer fixer = builder(3).addFix(PLAYER, fix("b", 2, 3)).build();
            final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.minimal());

            fixer.update(PLAYER, json("{}"), new DataVersion(1), new DataVersion(3), context);

            assertThat(context.getReport().warnings()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("are not reported")
    class NotReported {

        @Test
        @DisplayName("for a complete chain, from every version on it")
        void completeChain() {
            final DataFixer fixer = builder(4).addFix(PLAYER, fix("c", 3, 4))
                    .addFix(PLAYER, fix("a", 1, 2)).addFix(PLAYER, fix("b", 2, 3)).build();

            for (int from = 1; from <= 4; from++) {
                for (int to = from; to <= 4; to++) {
                    assertThat(warnings(fixer, PLAYER, from, to)).as("%s to %s", from, to).isEmpty();
                }
            }
        }

        @Test
        @DisplayName("for one fix over several versions without a fix of their own")
        void oneFixOverSeveralVersions() {
            final DataFixer fixer = builder(300).addFix(PLAYER, fix("a", 100, 300)).build();

            assertThat(warnings(fixer, PLAYER, 100, 300)).isEmpty();
        }

        @Test
        @DisplayName("for a type without any fix")
        void typeWithoutFixes() {
            final DataFixer fixer = builder(3).addFix(WORLD, fix("w", 1, 2)).build();

            assertThat(warnings(fixer, PLAYER, 1, 3)).isEmpty();
        }

        @Test
        @DisplayName("for versions that only changed another type")
        void versionsOfAnotherType() {
            final DataFixer fixer = builder(4)
                    .addFix(PLAYER, fix("p", 2, 3))
                    .addFix(WORLD, fix("w1", 1, 2)).addFix(WORLD, fix("w3", 3, 4)).build();

            assertThat(warnings(fixer, PLAYER, 1, 4)).isEmpty();
            assertThat(warnings(fixer, WORLD, 1, 4)).isEmpty();
        }

        @Test
        @DisplayName("for a skipped shortcut if the single steps cover the way")
        void shortcutBesideSingleSteps() {
            final DataFixer fixer = builder(3).addFix(PLAYER, fix("short", 1, 3))
                    .addFix(PLAYER, fix("a", 1, 2)).addFix(PLAYER, fix("b", 2, 3)).build();

            assertThat(warnings(fixer, PLAYER, 1, 2)).isEmpty();
            assertThat(warnings(fixer, PLAYER, 2, 3)).isEmpty();
        }

        @Test
        @DisplayName("for data in between that has its own fix")
        void dataInBetweenWithItsOwnFix() {
            final DataFixer fixer = builder(30).addFix(PLAYER, fix("a", 10, 20))
                    .addFix(PLAYER, fix("from-15", 15, 20)).addFix(PLAYER, fix("b", 20, 30)).build();

            assertThat(warnings(fixer, PLAYER, 15, 30)).isEmpty();
            assertThat(warnings(fixer, PLAYER, 10, 30)).isEmpty();
        }
    }

    @Test
    @DisplayName("A fix that stays at one version does not split a gap")
    void fixAtOneVersion() {
        final DataFixer fixer = builder(4).addFix(PLAYER, fix("repair", 2, 2)).addFix(PLAYER, fix("c", 3, 4)).build();

        assertThat(warnings(fixer, PLAYER, 1, 4)).singleElement().asString()
                .contains("the part from version 1 to version 3");
    }

    private static DataFixerBuilder builder(final int currentVersion) {
        return new DataFixerBuilder(new DataVersion(currentVersion));
    }

    private static DiagnosticContextImpl migrate(final DataFixer fixer,
                                                 final TypeReference type,
                                                 final int from,
                                                 final int to) {
        final DiagnosticContextImpl context = new DiagnosticContextImpl(DiagnosticOptions.defaults());
        fixer.update(type, json("{}"), new DataVersion(from), new DataVersion(to), context);
        return context;
    }

    private static List<String> warnings(final DataFixer fixer,
                                         final TypeReference type,
                                         final int from,
                                         final int to) {
        return migrate(fixer, type, from, to).getReport().warnings();
    }

    private static DataFix<JsonElement> fix(final String name, final int from, final int to) {
        return fix(name, from, to, data -> data);
    }

    private static DataFix<JsonElement> fix(final String name,
                                            final int from,
                                            final int to,
                                            final UnaryOperator<Dynamic<JsonElement>> body) {
        return new DataFix<>() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public DataVersion fromVersion() {
                return new DataVersion(from);
            }

            @Override
            public DataVersion toVersion() {
                return new DataVersion(to);
            }

            @Override
            public Dynamic<JsonElement> apply(final TypeReference type,
                                              final Dynamic<JsonElement> input,
                                              final DataFixerContext context) {
                return body.apply(input);
            }
        };
    }

    private static Dynamic<JsonElement> json(final String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }
}
