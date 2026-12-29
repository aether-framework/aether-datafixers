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

package de.splatgames.aether.datafixers.testkit.assertion;

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.testkit.factory.QuickFix;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import de.splatgames.aether.datafixers.testkit.harness.MigrationTester;
import de.splatgames.aether.datafixers.testkit.internal.DataEquality;
import de.splatgames.aether.datafixers.testkit.testsupport.NumberTree;
import de.splatgames.aether.datafixers.testkit.testsupport.Tree;
import org.assertj.core.api.Assertions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static de.splatgames.aether.datafixers.testkit.assertion.AetherAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Property tests of the rule that the testkit compares numbers by value in all six formats: the same data written
 * with different Java number classes is equal in every format and across formats, and a changed digit, or a number
 * written as text, is always found and named.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Number equality of the testkit, on generated trees in all six formats")
class NumberEqualityPropertyTest {

    private static final TypeReference TYPE = new TypeReference("data");

    @NotNull
    static LongStream seeds() {
        return Tree.seeds(200);
    }

    @NotNull
    private static String context(final long seed, @NotNull final String format, @NotNull final Object tree) {
        return "seed " + seed + ", " + format + ": " + NumberTree.text(tree);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the same data with other number classes passes isEqualTo, DataFixTester and MigrationTester")
    void sameDataIsEqualInEveryFormat(final long seed) {
        final NumberTree gen = new NumberTree(seed);
        final Map<String, Object> tree = gen.object();
        Tree.FORMATS.forEach((format, ops) -> assertThatCode(() -> allChecksPass(gen, ops, tree))
                .as(context(seed, format, tree)).doesNotThrowAnyException());
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("the same data is equal across every pair of formats, in both directions")
    void sameDataIsEqualAcrossFormats(final long seed) {
        final NumberTree gen = new NumberTree(seed);
        final Map<String, Object> tree = gen.object();
        Tree.FORMATS.forEach((format, ops) -> Tree.FORMATS.forEach((otherFormat, otherOps) -> {
            final Dynamic<?> one = gen.dynamic(ops, tree);
            final Dynamic<?> other = gen.dynamic(otherOps, tree);
            final String what = context(seed, format + " against " + otherFormat, tree);
            Assertions.assertThat(DataEquality.firstDifference(one, other)).as(what).isNull();
            Assertions.assertThat(DataEquality.firstDifference(other, one)).as(what).isNull();
        }));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a changed digit in any number fails isEqualTo and both harnesses, and the message names its path")
    void changedDigitIsAlwaysFound(final long seed) {
        final NumberTree gen = new NumberTree(seed);
        final Map<String, Object> tree = gen.object();
        final List<Map.Entry<String, BigDecimal>> numbers =
                new ArrayList<>(NumberTree.finiteNumberPaths(tree).entrySet());
        final Map.Entry<String, BigDecimal> target = numbers.get(gen.random().nextInt(numbers.size()));
        final BigDecimal changedValue = gen.changeOneDigit(target.getValue());
        final Object changed = NumberTree.replaced(tree, target.getKey(), changedValue);
        final String expectedStart = "First difference at '" + target.getKey() + "': expected the number ";
        Tree.FORMATS.forEach((format, ops) -> {
            final String what = context(seed, format, tree) + ", " + target.getKey() + " -> "
                    + changedValue.toPlainString();
            assertThatThrownBy(() -> equal(gen, ops, changed, tree)).as(what)
                    .isInstanceOf(AssertionError.class).hasMessageContaining(expectedStart);
            assertThatThrownBy(() -> fixTester(gen, ops, changed, tree)).as(what)
                    .isInstanceOf(AssertionError.class).hasMessageContaining(expectedStart);
            assertThatThrownBy(() -> migrationTester(gen, ops, changed, tree)).as(what)
                    .isInstanceOf(AssertionError.class).hasMessageContaining(expectedStart);
        });
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a number written as its text is never equal to the number")
    void textIsNeverEqualToNumber(final long seed) {
        final NumberTree gen = new NumberTree(seed);
        final Map<String, Object> tree = gen.object();
        final List<Map.Entry<String, BigDecimal>> numbers =
                new ArrayList<>(NumberTree.finiteNumberPaths(tree).entrySet());
        final Map.Entry<String, BigDecimal> target = numbers.get(gen.random().nextInt(numbers.size()));
        final String text = target.getValue().toPlainString();
        final Object changed = NumberTree.replaced(tree, target.getKey(), text);
        Tree.FORMATS.forEach((format, ops) -> assertThatThrownBy(() -> equal(gen, ops, changed, tree))
                .as(context(seed, format, tree) + ", " + target.getKey())
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("First difference at '" + target.getKey() + "': expected the number ")
                .hasMessageContaining(" but was the text \"" + text + "\""));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("data equality is symmetric across formats, for equal and for changed trees")
    void equalityIsSymmetric(final long seed) {
        final NumberTree gen = new NumberTree(seed);
        final Map<String, Object> tree = gen.object();
        final List<Map.Entry<String, BigDecimal>> numbers =
                new ArrayList<>(NumberTree.finiteNumberPaths(tree).entrySet());
        final Map.Entry<String, BigDecimal> target = numbers.get(gen.random().nextInt(numbers.size()));
        final Object other = gen.random().nextBoolean() ? tree
                : NumberTree.replaced(tree, target.getKey(), gen.changeOneDigit(target.getValue()));
        final boolean same = other == tree;
        final List<DynamicOps<?>> formats = new ArrayList<>(Tree.FORMATS.values());
        final DynamicOps<?> left = formats.get(gen.random().nextInt(formats.size()));
        final DynamicOps<?> right = formats.get(gen.random().nextInt(formats.size()));
        final Dynamic<?> one = gen.dynamic(left, tree);
        final Dynamic<?> two = gen.dynamic(right, other);
        final String what = "seed " + seed + ", " + left + " against " + right + ": " + NumberTree.text(tree)
                + " / " + NumberTree.text(other);
        Assertions.assertThat(DataEquality.equal(one, two)).as(what).isEqualTo(same);
        Assertions.assertThat(DataEquality.equal(two, one)).as(what).isEqualTo(same);
    }

    private static <T> void allChecksPass(@NotNull final NumberTree gen, @NotNull final DynamicOps<T> ops,
                                          @NotNull final Object tree) {
        equal(gen, ops, tree, tree);
        fixTester(gen, ops, tree, tree);
        migrationTester(gen, ops, tree, tree);
        // Every finite number also passes the integer checks if it is an integer in range
        NumberTree.finiteNumberPaths(tree).forEach((path, value) -> {
            if (value.stripTrailingZeros().scale() <= 0 && value.toBigInteger().bitLength() < 64) {
                at(assertThat(gen.dynamic(ops, tree)), path).hasLongValue(value.longValueExact());
            }
        });
    }

    /**
     * Navigates to a path such as {@code a.b[2]}; the generated keys contain neither dots nor brackets.
     */
    @NotNull
    private static <T> DynamicAssert<T> at(@NotNull final DynamicAssert<T> root, @NotNull final String path) {
        DynamicAssert<T> current = root;
        for (final String part : path.split("\\.")) {
            final int bracket = part.indexOf('[');
            current = current.field(bracket < 0 ? part : part.substring(0, bracket));
            if (bracket >= 0) {
                for (final String index : part.substring(bracket + 1, part.length() - 1).split("\\]\\[")) {
                    current = current.atIndex(Integer.parseInt(index));
                }
            }
        }
        return current;
    }

    private static <T> void equal(@NotNull final NumberTree gen, @NotNull final DynamicOps<T> ops,
                                  @NotNull final Object actual, @NotNull final Object expected) {
        assertThat(gen.dynamic(ops, actual)).isEqualTo(gen.dynamic(ops, expected));
    }

    private static <T> void fixTester(@NotNull final NumberTree gen, @NotNull final DynamicOps<T> ops,
                                      @NotNull final Object actual, @NotNull final Object expected) {
        DataFixTester.forFix(QuickFix.<T>identity("same", 1, 2))
                .forType(TYPE)
                .withInput(gen.dynamic(ops, actual))
                .expectOutput(gen.dynamic(ops, expected))
                .verify();
    }

    private static <T> void migrationTester(@NotNull final NumberTree gen, @NotNull final DynamicOps<T> ops,
                                            @NotNull final Object actual, @NotNull final Object expected) {
        MigrationTester.<T>withFixes(setup -> setup.addFix(TYPE, QuickFix.identity("same", 1, 2)))
                .forType(TYPE)
                .withInput(gen.dynamic(ops, actual))
                .from(1).to(2)
                .expectOutput(gen.dynamic(ops, expected))
                .verify();
    }
}
