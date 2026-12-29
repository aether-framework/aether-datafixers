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
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.testsupport.Mutator;
import de.splatgames.aether.datafixers.codec.testsupport.TreeGen;
import de.splatgames.aether.datafixers.codec.testsupport.Trees;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Applies random sequences of {@code set}, {@code remove}, {@code mergeToMap}, {@code mergeToList}, {@code get} and
 * {@code has} to each adapter and to a plain Java model at the same time.
 *
 * <p>The model follows the documentation of {@code DynamicOps} and the page of dynamic operations: {@code set}
 * replaces a field in place or adds it at the end, and makes a map with only the new field of data that is no map;
 * {@code remove} of a missing field or on no map changes nothing; {@code empty()} counts as an empty list or map when
 * merging; in {@code mergeToMap(map, other)} the fields of {@code other} win; any other first argument is an error.
 * TOML leaves out a field set to null and rejects null in a list. After each step the test also checks that no
 * argument changed and that the result shares nothing changeable with the inserted value.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Random operation sequences against a model")
class OpsModelTest {

    private static final int SEEDS = 200;

    private static final int STEPS = 25;

    private static final String[] KEYS = {"a", "b", "c", "", "a.b", "1", "null", "😀"};

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("every step gives the result of the model")
    void sequencesFollowTheModel(@NotNull final Format format) {
        TreeGen.seeds(SEEDS).forEach(seed -> new Run(format, seed).execute());
    }

    /** One sequence of steps on one adapter. */
    private static final class Run {

        @NotNull
        private final Format format;

        private final long seed;

        @NotNull
        private final DynamicOps<Object> ops;

        @NotNull
        private final TreeGen gen;

        @NotNull
        private final List<String> log = new ArrayList<>();

        @NotNull
        private Object model;

        @NotNull
        private Object tree;

        Run(@NotNull final Format format, final long seed) {
            this.format = format;
            this.seed = seed;
            this.ops = format.ops();
            this.gen = new TreeGen(seed, false, 3, 4);
            this.model = Trees.expectedIn(format, this.gen.document());
            this.tree = Trees.build(this.ops, this.model);
        }

        void execute() {
            for (int step = 0; step < STEPS; step++) {
                switch (this.gen.random().nextInt(7)) {
                    case 0 -> this.set();
                    case 1 -> this.remove();
                    case 2 -> this.mergeKey();
                    case 3 -> this.mergeMap();
                    case 4 -> this.mergeList();
                    case 5 -> this.replace();
                    default -> this.query();
                }
                this.compare(this.model, this.tree, "state");
            }
        }

        @NotNull
        private String key() {
            return this.gen.random().nextInt(5) == 0 ? this.gen.key() : KEYS[this.gen.random().nextInt(KEYS.length)];
        }

        @NotNull
        private Object newValue() {
            return this.gen.random().nextInt(6) == 0 ? Trees.NULL : Trees.expectedIn(this.format, this.gen.value());
        }

        private void set() {
            final String key = this.key();
            final Object value = this.newValue();
            this.log.add("set(" + key + ", " + value + ")");
            final Object inserted = Trees.build(this.ops, value);
            final Object before = this.tree;
            final Object result = this.ops.set(before, key, inserted);
            this.checkUntouched(before, this.model, inserted, value);
            final Map<String, Object> next = this.model instanceof Map<?, ?> map ? copy(map) : new LinkedHashMap<>();
            this.put(next, key, value);
            this.accept(result, next, inserted);
        }

        private void remove() {
            final String key = this.key();
            this.log.add("remove(" + key + ")");
            final Object before = this.tree;
            final Object result = this.ops.remove(before, key);
            this.checkUntouched(before, this.model, null, null);
            if (this.model instanceof Map<?, ?> map) {
                final Map<String, Object> next = copy(map);
                next.remove(key);
                this.accept(result, next, null);
            } else {
                this.accept(result, this.model, null);
            }
        }

        private void mergeKey() {
            final String key = this.key();
            final Object value = this.newValue();
            this.log.add("mergeToMap(" + key + ", " + value + ")");
            final Object inserted = Trees.build(this.ops, value);
            final Object before = this.tree;
            final DataResult<Object> result = this.ops.mergeToMap(before, this.ops.createString(key), inserted);
            this.checkUntouched(before, this.model, inserted, value);
            if (this.model instanceof Map<?, ?> || this.model == Trees.NULL) {
                final Map<String, Object> next = this.model instanceof Map<?, ?> map ? copy(map)
                        : new LinkedHashMap<>();
                this.put(next, key, value);
                this.accept(this.success(result), next, inserted);
            } else {
                this.failure(result);
            }
        }

        private void mergeMap() {
            final Object other = this.gen.random().nextInt(5) == 0 ? Trees.NULL
                    : Trees.expectedIn(this.format, this.gen.document());
            this.log.add("mergeToMap(" + other + ")");
            final Object inserted = Trees.build(this.ops, other);
            final Object before = this.tree;
            final DataResult<Object> result = this.ops.mergeToMap(before, inserted);
            this.checkUntouched(before, this.model, inserted, other);
            if (this.model instanceof Map<?, ?> || this.model == Trees.NULL) {
                final Map<String, Object> next = this.model instanceof Map<?, ?> map ? copy(map)
                        : new LinkedHashMap<>();
                if (other instanceof Map<?, ?> fields) {
                    fields.forEach((key, value) -> this.put(next, (String) key, value));
                }
                this.accept(this.success(result), next, inserted);
            } else {
                this.failure(result);
            }
        }

        private void mergeList() {
            final Object value = this.newValue();
            this.log.add("mergeToList(" + value + ")");
            final Object inserted = Trees.build(this.ops, value);
            final Object before = this.tree;
            final DataResult<Object> result = this.ops.mergeToList(before, inserted);
            this.checkUntouched(before, this.model, inserted, value);
            final boolean listLike = this.model instanceof List<?> || this.model == Trees.NULL;
            if (listLike && (value != Trees.NULL || this.format.hasNull())) {
                final List<Object> next = this.model instanceof List<?> list ? new ArrayList<>(list)
                        : new ArrayList<>();
                next.add(value);
                this.accept(this.success(result), next, inserted);
            } else {
                this.failure(result);
            }
        }

        private void replace() {
            final Object value = switch (this.gen.random().nextInt(4)) {
                case 0 -> Trees.NULL;
                case 1 -> new ArrayList<>(List.of(1, "x"));
                default -> Trees.expectedIn(this.format, this.gen.value());
            };
            this.log.add("replace(" + value + ")");
            this.model = value;
            this.tree = Trees.build(this.ops, value);
        }

        private void query() {
            for (final String key : KEYS) {
                final Object expected = this.model instanceof Map<?, ?> map ? map.get(key) : null;
                final boolean has = this.ops.has(this.tree, key);
                final Object got = this.ops.get(this.tree, key);
                if (has != (expected != null)) {
                    this.fail("has(" + key + ") is " + has);
                }
                if (expected == null) {
                    if (got != null) {
                        this.fail("get(" + key + ") of a missing field is " + got);
                    }
                } else if (got == null) {
                    this.fail("get(" + key + ") is Java null for " + expected);
                } else {
                    this.compare(expected, got, "get(" + key + ")");
                }
            }
        }

        private void put(@NotNull final Map<String, Object> map, @NotNull final String key,
                         @NotNull final Object value) {
            if (value == Trees.NULL && !this.format.hasNull()) {
                map.remove(key);
            } else {
                map.put(key, value);
            }
        }

        @NotNull
        private Object success(@NotNull final DataResult<Object> result) {
            final Optional<Object> value = result.result();
            if (value.isEmpty()) {
                this.fail("error " + result.error().orElse("?") + " where the model succeeds");
            }
            return value.orElseThrow();
        }

        private void failure(@NotNull final DataResult<Object> result) {
            if (result.isSuccess()) {
                this.fail("success " + result.result().orElseThrow() + " where the model fails");
            }
        }

        private void accept(@NotNull final Object result, @NotNull final Object next,
                            @Nullable final Object inserted) {
            this.compare(next, result, "result");
            if (inserted != null) {
                Mutator.mutate(this.format, inserted);
                this.compare(next, result, "result after the inserted value changed");
            }
            this.model = next;
            this.tree = result;
        }

        private void checkUntouched(@NotNull final Object before, @NotNull final Object beforeModel,
                                    @Nullable final Object inserted, @Nullable final Object insertedModel) {
            this.compare(beforeModel, before, "first argument after the call");
            if (inserted != null && insertedModel != null) {
                this.compare(insertedModel, inserted, "inserted value after the call");
            }
        }

        private void compare(@NotNull final Object expected, @NotNull final Object actual,
                             @NotNull final String what) {
            final String mismatch = Trees.mismatch(expected, Trees.read(this.ops, actual));
            if (mismatch != null) {
                this.fail(what + ": " + mismatch);
            }
        }

        private void fail(@NotNull final String message) {
            OpsModelTest.fail(this.format, this.seed, this.log, message);
        }

        @NotNull
        private static Map<String, Object> copy(@NotNull final Map<?, ?> map) {
            final Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, value) -> copy.put((String) key, value));
            return copy;
        }
    }

    private static void fail(@NotNull final Format format, final long seed, @NotNull final List<String> log,
                             @NotNull final String message) {
        org.junit.jupiter.api.Assertions.fail("seed " + seed + ", " + format + ", after " + log + ": " + message);
    }
}
