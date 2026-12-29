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

package de.splatgames.aether.datafixers.testkit.harness;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Bool;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Int;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Node;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Obj;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree.Str;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs generated chains of {@link QuickFix} fixes through {@link MigrationTester} in all six formats and compares the
 * result with a model of the fixes on a plain map; checks the documented configuration errors and messages.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("MigrationTester against a model of its fixes")
class MigrationTesterModelTest {

    private static final TypeReference TYPE = new TypeReference("settings");

    private static final List<String> KEYS = List.of("a", "b", "c", "name", "theme", "größe");

    @NotNull
    static LongStream seeds() {
        return Tree.seeds(120);
    }

    /**
     * One generated fix: its kind and the fields it names.
     */
    private record Step(@NotNull String kind, @NotNull String field, @NotNull String other, int number) {

        @NotNull
        <T> DataFix<T> fix(@NotNull final DynamicOps<T> ops, final int from) {
            final String name = this.kind + "_" + from;
            return switch (this.kind) {
                case "rename" -> QuickFix.renameField(ops, name, from, from + 1, this.field, this.other);
                case "addString" -> QuickFix.addStringField(ops, name, from, from + 1, this.field, this.other);
                case "addInt" -> QuickFix.addIntField(ops, name, from, from + 1, this.field, this.number);
                case "addBool" -> QuickFix.addBooleanField(ops, name, from, from + 1, this.field, this.number > 0);
                default -> QuickFix.removeField(ops, name, from, from + 1, this.field);
            };
        }

        /**
         * Applies the documented effect of the fix to the model.
         */
        void apply(@NotNull final Map<String, Node> model) {
            switch (this.kind) {
                case "rename" -> {
                    final Node value = model.remove(this.field);
                    if (value != null) {
                        model.put(this.other, value);
                    }
                }
                case "addString" -> model.putIfAbsent(this.field, new Str(this.other));
                case "addInt" -> model.putIfAbsent(this.field, new Int(this.number));
                case "addBool" -> model.putIfAbsent(this.field, new Bool(this.number > 0));
                default -> model.remove(this.field);
            }
        }
    }

    @NotNull
    private static List<Step> steps(@NotNull final SplittableRandom random) {
        final List<String> kinds = List.of("rename", "addString", "addInt", "addBool", "remove");
        final List<Step> steps = new ArrayList<>();
        final int count = 1 + random.nextInt(6);
        for (int index = 0; index < count; index++) {
            steps.add(new Step(kinds.get(random.nextInt(kinds.size())), KEYS.get(random.nextInt(KEYS.size())),
                    KEYS.get(random.nextInt(KEYS.size())), random.nextInt(-3, 3)));
        }
        return steps;
    }

    @NotNull
    private static Obj input(@NotNull final SplittableRandom random) {
        final Map<String, Node> fields = new LinkedHashMap<>();
        for (final String key : KEYS) {
            if (random.nextBoolean()) {
                fields.put(key, random.nextBoolean() ? new Str("v" + random.nextInt(9)) : new Int(random.nextInt(9)));
            }
        }
        return new Obj(fields);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("verify passes for the output of the model and fails for any other output")
    void verifyMatchesModel(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final Obj input = input(random);
        final List<Step> steps = steps(random);
        final int from = 1 + random.nextInt(steps.size());
        final int to = from + random.nextInt(steps.size() - from + 2);
        final Map<String, Node> model = new LinkedHashMap<>(input.fields());
        for (int version = from; version < to; version++) {
            steps.get(version - 1).apply(model);
        }
        final Obj expected = new Obj(model);
        final Map<String, Node> wrongFields = new LinkedHashMap<>(model);
        wrongFields.put("extra", new Str("x"));
        final Obj wrong = new Obj(wrongFields);

        Tree.FORMATS.forEach((format, ops) -> {
            final String what = "seed " + seed + ", " + format + ", v" + from + " -> v" + to + ", " + steps
                    + ", input " + input.text();
            assertThatCode(() -> run(ops, steps, input, from, to, expected)).as(what).doesNotThrowAnyException();
            assertThatThrownBy(() -> run(ops, steps, input, from, to, wrong)).as(what)
                    .isInstanceOf(AssertionError.class)
                    .hasMessageStartingWith(String.format(
                            "Migration from v%d to v%d did not produce expected output.%nExpected:%n  ", from, to));
        });
    }

    private static <T> void run(@NotNull final DynamicOps<T> ops, @NotNull final List<Step> steps,
                                @NotNull final Obj input, final int from, final int to, @NotNull final Obj expected) {
        MigrationTester.<T>withFixes(setup -> {
                    for (int index = 0; index < steps.size(); index++) {
                        setup.addFix(TYPE, steps.get(index).fix(ops, index + 1));
                    }
                })
                .forType(TYPE)
                .withInput(Tree.dynamic(ops, input))
                .from(from).to(to)
                .expectOutput(Tree.dynamic(ops, expected))
                .verify();
    }

    @Nested
    @DisplayName("configuration")
    class Configuration {

        @NotNull
        private MigrationTester<Object> tester() {
            return MigrationTester.withFixes(setup -> setup.addFix(TYPE, QuickFix.identity("noop", 1, 2)));
        }

        @NotNull
        private Dynamic<Object> data() {
            @SuppressWarnings("unchecked") final DynamicOps<Object> ops =
                    (DynamicOps<Object>) Objects.requireNonNull(Tree.FORMATS.get("snakeyaml"));
            return Tree.dynamic(ops, new Obj(Map.of("a", new Int(1))));
        }

        @Test
        @DisplayName("each missing setting is named in the order type, input, source, target")
        void missingSettingsAreNamed() {
            assertThatThrownBy(() -> this.tester().verify()).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Type reference not set. Call forType() before migrate() or verify().");
            assertThatThrownBy(() -> this.tester().forType(TYPE).migrate()).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Input not set. Call withInput() before migrate() or verify().");
            assertThatThrownBy(() -> this.tester().forType(TYPE).withInput(this.data()).migrate())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Source version not set. Call from() before migrate() or verify().");
            assertThatThrownBy(() -> this.tester().forType(TYPE).withInput(this.data()).from(1).verify())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Target version not set. Call to() before migrate() or verify().");
        }

        @Test
        @DisplayName("verify without expectOutput checks no data")
        void verifyWithoutExpectationChecksNothing() {
            assertThatCode(() -> this.tester().forType(TYPE).withInput(this.data()).from(1).to(2).verify())
                    .doesNotThrowAnyException();
        }

        @Test
        @SuppressWarnings("NullAway")
        @DisplayName("every setter rejects null with the name of its parameter")
        void settersRejectNull() {
            assertThatThrownBy(() -> this.tester().forType((TypeReference) null))
                    .isInstanceOf(NullPointerException.class).hasMessage("type must not be null");
            assertThatThrownBy(() -> this.tester().forType((String) null))
                    .isInstanceOf(NullPointerException.class).hasMessage("typeId must not be null");
            assertThatThrownBy(() -> this.tester().withInput(null))
                    .isInstanceOf(NullPointerException.class).hasMessage("input must not be null");
            assertThatThrownBy(() -> this.tester().expectOutput(null))
                    .isInstanceOf(NullPointerException.class).hasMessage("expected must not be null");
            assertThatThrownBy(() -> MigrationTester.forFixer(null))
                    .isInstanceOf(NullPointerException.class).hasMessage("fixer must not be null");
        }

        @Test
        @DisplayName("migrate returns the migrated data for further checks")
        void migrateReturnsData() {
            assertThat(this.tester().forType("settings").withInput(this.data()).from(1).to(2).migrate())
                    .hasIntField("a", 1).hasOnlyFields("a");
        }
    }
}
