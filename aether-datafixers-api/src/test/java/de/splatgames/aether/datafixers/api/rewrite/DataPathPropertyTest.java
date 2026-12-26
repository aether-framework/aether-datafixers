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


package de.splatgames.aether.datafixers.api.rewrite;

import com.code_intelligence.jazzer.api.FuzzedDataProvider;
import com.code_intelligence.jazzer.junit.FuzzTest;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.testsupport.ObjectTrees;
import de.splatgames.aether.datafixers.api.testsupport.WarningRecorder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Laws of {@link DataPath} on random trees and paths: parsing round trips, reading agrees with a plain walk, a value
 * written can be read back, writing twice equals writing once, and other paths stay untouched. A fuzz test feeds
 * arbitrary text as path and checks that only a path with an empty segment is rejected.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("DataPath laws")
class DataPathPropertyTest {

    private static final int CASES = 400;

    @NotNull
    static LongStream seeds() {
        return LongStream.of(ObjectTrees.SEEDS);
    }

    @NotNull
    private static Dynamic<?> dynamic(@NotNull final Object value) {
        return new Dynamic<>(TestOps.INSTANCE, value);
    }

    @Nullable
    private static Object walk(@NotNull final Object root, @NotNull final List<String> segments) {
        Object current = root;
        for (final String segment : segments) {
            if (current instanceof Map<?, ?> map) {
                current = map.get(segment);
            } else if (current instanceof List<?> list) {
                final int index = segment.matches("0|[1-9][0-9]{0,8}") ? Integer.parseInt(segment) : -1;
                current = index >= 0 && index < list.size() ? list.get(index) : null;
            } else {
                return null;
            }
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    @Nullable
    private static Object read(@NotNull final DataPath path, @NotNull final Object root) {
        final Dynamic<?> value = path.get(dynamic(root));
        return value == null ? null : value.value();
    }

    private static boolean related(@NotNull final List<String> a, @NotNull final List<String> b) {
        final int common = Math.min(a.size(), b.size());
        return a.subList(0, common).equals(b.subList(0, common));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("parse rejects exactly the texts with an empty segment and prints the others unchanged")
    void parseRoundTrip(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        final String[] pieces = {"a", ".", "0", " ", "\u00e9", "\uD83D\uDE00", "-"};
        for (int i = 0; i < CASES; i++) {
            final StringBuilder text = new StringBuilder();
            final int length = random.nextInt(7);
            for (int j = 0; j < length; j++) {
                text.append(pieces[random.nextInt(pieces.length)]);
            }
            final String path = text.toString();
            final boolean empty = Arrays.asList(path.split("\\.", -1)).contains("");
            if (empty) {
                assertThatIllegalArgumentException().as("seed %d case %d '%s'", seed, i, path)
                        .isThrownBy(() -> DataPath.parse(path))
                        .withMessage("path must not have an empty segment: '" + path + "'");
            } else {
                assertThat(DataPath.parse(path)).as("seed %d case %d", seed, i).hasToString(path);
            }
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("get agrees with a plain walk through objects and list indexes")
    void getAgreesWithWalk(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Map<String, Object> root = ObjectTrees.object(random);
            final List<String> segments = ObjectTrees.path(random);
            assertThat(read(DataPath.parse(String.join(".", segments)), root))
                    .as("seed %d case %d %s in %s", seed, i, segments, root).isEqualTo(walk(root, segments));
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("set: what is written can be read back, twice equals once, and other paths stay as they were")
    void setLaws(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Map<String, Object> root = ObjectTrees.object(random);
            final String before = root.toString();
            final List<String> segments = ObjectTrees.path(random);
            final List<String> other = ObjectTrees.path(random);
            final DataPath path = DataPath.parse(String.join(".", segments));
            final Object value = ObjectTrees.value(random, 1);
            final Object second = ObjectTrees.value(random, 1);
            final String label = "seed " + seed + " case " + i + " " + segments + " = " + value + " in " + root;

            final WarningRecorder warnings = new WarningRecorder();
            final boolean accepted = RuleWarnings.callWith(warnings, () -> path.accepts("rule", dynamic(root)));
            final Object written = path.set(dynamic(root), dynamic(value)).value();

            assertThat(root.toString()).as("input untouched: " + label).isEqualTo(before);
            assertThat(warnings.warnings()).as("a warning exactly when refused: " + label)
                    .hasSize(accepted ? 0 : 1);
            if (accepted) {
                assertThat(read(path, written)).as("set-get: " + label).isEqualTo(value);
            } else {
                assertThat(written).as("refused path changes nothing: " + label).isEqualTo(root);
            }
            final Object twice = path.set(dynamic(written), dynamic(second)).value();
            assertThat(twice).as("set-set: " + label)
                    .isEqualTo(path.set(dynamic(root), dynamic(second)).value());
            if (!related(segments, other)) {
                assertThat(walk(written, other)).as("other path " + other + ": " + label)
                        .isEqualTo(walk(root, other));
            }
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("remove: an object field is gone afterwards, a missing one changes nothing, others stay")
    void removeLaws(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Map<String, Object> root = ObjectTrees.object(random);
            final List<String> segments = ObjectTrees.path(random);
            final List<String> other = ObjectTrees.path(random);
            final DataPath path = DataPath.parse(String.join(".", segments));
            final String label = "seed " + seed + " case " + i + " " + segments + " in " + root;

            final Object removed = path.remove(dynamic(root)).value();

            final Object parent = walk(root, segments.subList(0, segments.size() - 1));
            if (walk(root, segments) == null) {
                assertThat(removed).as("missing: " + label).isEqualTo(root);
            } else if (parent instanceof Map<?, ?>) {
                assertThat(walk(removed, segments)).as("gone: " + label).isNull();
                if (!related(segments, other)) {
                    assertThat(walk(removed, other)).as("other " + other + ": " + label).isEqualTo(walk(root, other));
                }
            } else {
                final List<?> before = (List<?>) java.util.Objects.requireNonNull(parent);
                final Object after = walk(removed, segments.subList(0, segments.size() - 1));
                assertThat((List<?>) after).as("one entry less: " + label).hasSize(before.size() - 1);
            }
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("move: the value ends at the target, or nothing changes and one warning says why")
    void moveLaws(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Map<String, Object> root = ObjectTrees.object(random);
            final String before = root.toString();
            final List<List<String>> entries = new ArrayList<>();
            collectEntries(root, new ArrayList<>(), entries);
            final boolean inList = !entries.isEmpty() && random.nextBoolean();
            final List<String> source = inList ? entries.get(random.nextInt(entries.size())) : ObjectTrees.path(random);
            final List<String> target;
            if (inList || random.nextInt(3) == 0) {
                // the same parent, so that two entries of one list meet often
                target = new ArrayList<>(source.subList(0, source.size() - 1));
                target.add(Integer.toString(random.nextInt(4)));
                if (random.nextInt(4) == 0) {
                    target.add(ObjectTrees.name(random));
                }
            } else {
                target = ObjectTrees.path(random);
            }
            final Object value = walk(root, source);
            final String label = "seed " + seed + " case " + i + " " + source + " -> " + target + " in " + root;

            final WarningRecorder warnings = new WarningRecorder();
            final Object moved = RuleWarnings.callWith(warnings, () -> DataPath.parse(String.join(".", source))
                    .move("rule", dynamic(root), DataPath.parse(String.join(".", target))).value());

            assertThat(root.toString()).as("input untouched: " + label).isEqualTo(before);
            if (value == null || source.equals(target)) {
                assertThat(moved).as("nothing to move: " + label).isEqualTo(root);
                assertThat(warnings.warnings()).as("no warning: " + label).isEmpty();
            } else if (walk(moved, target) == null || !walk(moved, target).equals(value)) {
                assertThat(moved).as("refused move changes nothing: " + label).isEqualTo(root);
                assertThat(warnings.warnings()).as("refused move warns once: " + label).hasSize(1)
                        .allMatch(w -> w.startsWith("rule: nothing was changed, because "));
            }
        }
    }

    /**
     * Collects the paths of all list entries in a tree, the entries of lists inside lists included.
     */
    private static void collectEntries(@NotNull final Object value,
                                       @NotNull final List<String> at,
                                       @NotNull final List<List<String>> found) {
        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                at.add(Integer.toString(i));
                found.add(List.copyOf(at));
                collectEntries(list.get(i), at, found);
                at.remove(at.size() - 1);
            }
        } else if (value instanceof Map<?, ?> map) {
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                at.add(String.valueOf(entry.getKey()));
                collectEntries(entry.getValue(), at, found);
                at.remove(at.size() - 1);
            }
        }
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("move inside one list: the entry changes its place, and the list keeps all entries")
    void moveInsideOneList(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final int size = random.nextInt(6);
            final List<Object> list = new ArrayList<>();
            for (int k = 0; k < size; k++) {
                list.add(k * 10);
            }
            final List<String> parent = switch (random.nextInt(3)) {
                case 0 -> List.of();
                case 1 -> List.of("l");
                default -> List.of("a", "1");
            };
            final Object root = parent.isEmpty() ? List.copyOf(list)
                    : parent.size() == 1 ? Map.of("l", List.copyOf(list)) : Map.of("a", List.of("x", List.copyOf(list)));
            final int from = random.nextInt(size + 1);
            final int to = random.nextInt(size + 2);
            final List<String> source = new ArrayList<>(parent);
            source.add(Integer.toString(from));
            final List<String> target = new ArrayList<>(parent);
            target.add(Integer.toString(to));
            final String label = "seed " + seed + " case " + i + " " + source + " -> " + target + " in " + root;

            final WarningRecorder warnings = new WarningRecorder();
            final Object moved = RuleWarnings.callWith(warnings, () -> DataPath.parse(String.join(".", source))
                    .move("rule", dynamic(root), DataPath.parse(String.join(".", target))).value());

            if (from >= size || from == to) {
                assertThat(moved).as("nothing to move: " + label).isEqualTo(root);
                assertThat(warnings.warnings()).as("no warning: " + label).isEmpty();
            } else if (to >= size) {
                assertThat(moved).as("no such index: " + label).isEqualTo(root);
                assertThat(warnings.warnings()).as("one warning: " + label).containsExactly(
                        "rule: nothing was changed, because " + (parent.isEmpty() ? "the data" : "'"
                                + String.join(".", parent) + "'") + " is a list and has no entry '" + to + "'");
            } else {
                final List<Object> expected = new ArrayList<>(list);
                expected.add(to, expected.remove(from));
                assertThat(walk(moved, parent)).as("new order: " + label).isEqualTo(expected);
                assertThat(walk(moved, target)).as("value at the target: " + label).isEqualTo(from * 10);
                assertThat(warnings.warnings()).as("nothing replaced: " + label).isEmpty();
            }
        }
    }

    @Test
    @DisplayName("a parsed path is cached and reused for the same text")
    void parsedPathsAreShared() {
        assertThat(DataPath.parse("a.b.c")).isSameAs(DataPath.parse("a.b.c"));
    }

    /**
     * Arbitrary text as path, on a fixed tree: only a text with an empty segment is refused, and reading, writing,
     * removing and checking never throw.
     */
    @FuzzTest(maxDuration = "30s")
    void anyTextIsAPathOrRejected(@NotNull final FuzzedDataProvider data) {
        final String text = data.consumeRemainingAsString();
        final DataPath path;
        try {
            path = DataPath.parse(text);
        } catch (final IllegalArgumentException e) {
            assertThat(Arrays.asList(text.split("\\.", -1))).contains("");
            return;
        }
        assertThat(path).hasToString(text);
        final List<String> segments = new ArrayList<>(Arrays.asList(text.split("\\.", -1)));
        final Map<String, Object> root = ObjectTrees.object(new SplittableRandom(text.hashCode()));
        final Object written = path.set(dynamic(root), dynamic("v")).value();
        final boolean accepted = RuleWarnings.callWith(new WarningRecorder(), () -> path.accepts("f", dynamic(root)));
        if (accepted) {
            assertThat(walk(written, segments)).isEqualTo("v");
        }
        path.remove(dynamic(root));
        assertThat(read(path, root)).isEqualTo(walk(root, segments));
    }
}
