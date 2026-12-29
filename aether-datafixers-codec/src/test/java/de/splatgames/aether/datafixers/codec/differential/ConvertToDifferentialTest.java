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

package de.splatgames.aether.datafixers.codec.differential;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Runs the same generated trees through all six adapters and through {@code convertTo} between every pair.
 *
 * <p>The oracle is the documentation of {@code DynamicOps#convertTo} and of the page that compares the adapters:
 * text, booleans, lists, maps and the order of fields arrive unchanged, a number keeps its value and stays whole if
 * it was whole, null stays null, and TOML leaves out a field with null and rejects null in a list with an
 * {@link IllegalArgumentException}. Each failure names the seed that replays it.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("All six adapters against each other")
class ConvertToDifferentialTest {

    private static final int SEEDS = 150;

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("a tree built in memory reads back as the same model")
    void buildThenReadGivesTheModel(@NotNull final Format format) {
        TreeGen.seeds(SEEDS * 2).forEach(seed -> {
            final Object model = new TreeGen(seed, format.hasNull(), 5, 6).value();
            final Object actual = Trees.read(format.ops(), Trees.build(format.ops(), model));
            check("seed " + seed + ", " + format, Trees.expectedIn(format, model), actual);
        });
    }

    @TestFactory
    @DisplayName("convertTo keeps the data between every pair of adapters")
    @NotNull
    Stream<DynamicTest> convertToKeepsTheData() {
        final List<DynamicTest> tests = new ArrayList<>();
        for (final Format source : Format.values()) {
            for (final Format target : Format.values()) {
                tests.add(DynamicTest.dynamicTest(source + " -> " + target, () -> convertAll(source, target)));
            }
        }
        return tests.stream();
    }

    private static void convertAll(@NotNull final Format source, @NotNull final Format target) {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final Object model = new TreeGen(seed, source.hasNull(), 5, 6).value();
            final Object tree = Trees.build(source.ops(), model);
            final String context = "seed " + seed + ", " + source + " -> " + target;
            final Object input = Trees.expectedIn(source, model);
            if (!target.hasNull() && Trees.hasNullInList(input)) {
                assertThatThrownBy(() -> target.ops().convertTo(source.ops(), tree)).as(context)
                        .isInstanceOf(IllegalArgumentException.class);
                return;
            }
            final Object converted = target.ops().convertTo(source.ops(), tree);
            check(context, Trees.expectedIn(target, input), Trees.read(target.ops(), converted));
            check(context + " (source unchanged)", input, Trees.read(source.ops(), tree));
        });
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("a walk through random adapters keeps the data")
    void randomWalkKeepsTheData(@NotNull final Format start) {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            final TreeGen gen = new TreeGen(seed, false, 4, 5);
            final Object model = gen.value();
            final List<Format> path = new ArrayList<>(List.of(start));
            Object tree = Trees.build(start.ops(), model);
            Object expected = Trees.expectedIn(start, model);
            for (int step = 0; step < 6; step++) {
                final Format previous = path.get(path.size() - 1);
                final Format next = Format.values()[gen.random().nextInt(Format.values().length)];
                tree = next.ops().convertTo(previous.ops(), tree);
                expected = Trees.expectedIn(next, expected);
                path.add(next);
            }
            check("seed " + seed + ", path " + path, expected, Trees.read(path.get(path.size() - 1).ops(), tree));
        });
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("convertTo is deterministic: two conversions of one tree are equal")
    void convertToIsDeterministic(@NotNull final Format target) {
        TreeGen.seeds(SEEDS).forEach(seed -> {
            for (final Format source : Format.values()) {
                final Object model = new TreeGen(seed, false, 4, 5).value();
                final Object tree = Trees.build(source.ops(), model);
                final DynamicOps<Object> ops = target.ops();
                final Object first = ops.convertTo(source.ops(), tree);
                final Object second = ops.convertTo(source.ops(), tree);
                if (!Arrays.deepEquals(new Object[] {first}, new Object[] {second})) {
                    fail("seed " + seed + ", " + source + " -> " + target + ": " + first + " vs " + second);
                }
            }
        });
    }

    private static void check(@NotNull final String context, @NotNull final Object expected,
                              @NotNull final Object actual) {
        final String mismatch = Trees.mismatch(expected, actual);
        if (mismatch != null) {
            fail(context + ": " + mismatch);
        }
    }
}
