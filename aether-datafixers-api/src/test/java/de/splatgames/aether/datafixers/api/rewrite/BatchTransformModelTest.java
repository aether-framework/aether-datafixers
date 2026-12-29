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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.testsupport.ObjectTrees;
import de.splatgames.aether.datafixers.api.testsupport.WarningRecorder;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Consumer;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Random sequences of {@link BatchTransform} operations against a model on plain maps: the operations run in the
 * order they were added, a later one sees the result of an earlier one, and the documented warnings appear. The
 * batch is checked directly and as {@link Rules#batch} rule.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("BatchTransform against a model")
class BatchTransformModelTest {

    private static final int CASES = 300;

    @NotNull
    static LongStream seeds() {
        return LongStream.of(ObjectTrees.SEEDS);
    }

    /**
     * The model state: the data and the warnings so far.
     */
    private static final class Model {
        private Object data;
        private final List<String> warnings = new ArrayList<>();

        private Model(@NotNull final Object data) {
            this.data = data;
        }

        @NotNull
        private static String kind(@NotNull final Object value) {
            if (value instanceof List<?>) {
                return "a list";
            }
            if (value instanceof String) {
                return "a text";
            }
            return value instanceof Number ? "a number" : "a boolean";
        }

        @NotNull
        @SuppressWarnings("unchecked")
        private Map<String, Object> map() {
            return new LinkedHashMap<>((Map<String, Object>) this.data);
        }

        private boolean writable(@NotNull final String rule) {
            if (this.data instanceof Map<?, ?>) {
                return true;
            }
            this.warnings.add(rule + ": nothing was changed, because the data is " + kind(this.data)
                    + " and not an object");
            return false;
        }

        void rename(@NotNull final String from, @NotNull final String to) {
            if (!(this.data instanceof Map<?, ?> map) || !map.containsKey(from)) {
                return;
            }
            final Map<String, Object> copy = this.map();
            final Object value = copy.remove(from);
            if (copy.containsKey(to) && !copy.get(to).equals(value)) {
                this.warnings.add("batch rename(" + from + " -> " + to + "): '" + to
                        + "' already had another value, which was replaced and is lost");
            }
            copy.put(to, value);
            this.data = copy;
        }

        void remove(@NotNull final String field) {
            if (this.data instanceof Map<?, ?>) {
                final Map<String, Object> copy = this.map();
                copy.remove(field);
                this.data = copy;
            }
        }

        void set(@NotNull final String field, @NotNull final Object value, final boolean onlyIfMissing,
                 @NotNull final String rule) {
            if (onlyIfMissing && this.data instanceof Map<?, ?> map && map.containsKey(field)) {
                return;
            }
            if (this.writable(rule)) {
                final Map<String, Object> copy = this.map();
                copy.put(field, value);
                this.data = copy;
            }
        }

        void transform(@NotNull final String field) {
            if (this.data instanceof Map<?, ?> map && map.containsKey(field)) {
                final Map<String, Object> copy = this.map();
                copy.put(field, List.of(copy.get(field)));
                this.data = copy;
            }
        }
    }

    @NotNull
    private static Object sizeOf(@NotNull final Object data) {
        return data instanceof Map<?, ?> map ? map.size() : -1;
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    @DisplayName("a random batch gives the model's data and warnings, directly and as a rule")
    void batchMatchesModel(final long seed) {
        final SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CASES; i++) {
            final Object input = random.nextInt(6) == 0 ? ObjectTrees.value(random, 1) : ObjectTrees.object(random);
            final Model model = new Model(input);
            final List<Consumer<BatchTransform<Object>>> steps = new ArrayList<>();
            final List<String> names = new ArrayList<>();
            final int count = 1 + random.nextInt(5);
            for (int j = 0; j < count; j++) {
                final String field = ObjectTrees.name(random);
                final String other = ObjectTrees.name(random);
                final Object value = ObjectTrees.value(random, 1);
                switch (random.nextInt(7)) {
                    case 0 -> {
                        steps.add(b -> b.rename(field, other));
                        model.rename(field, other);
                        names.add("rename " + field + " " + other);
                    }
                    case 1 -> {
                        steps.add(b -> b.remove(field));
                        model.remove(field);
                        names.add("remove " + field);
                    }
                    case 2 -> {
                        steps.add(b -> b.setStatic(field, new Dynamic<>(TestOps.INSTANCE, value)));
                        model.set(field, value, false, "batch set(" + field + ")");
                        names.add("setStatic " + field + " " + value);
                    }
                    case 3 -> {
                        // The function receives the whole object
                        final Object size = model.data instanceof Map<?, ?> ? sizeOf(model.data) : 0;
                        steps.add(b -> b.set(field, d -> d.createInt((Integer) sizeOf(d.value()))));
                        model.set(field, size, false, "batch set(" + field + ")");
                        names.add("set " + field + " size");
                    }
                    case 4 -> {
                        steps.add(b -> b.transform(field, d -> d.createList(java.util.stream.Stream.of(d))));
                        model.transform(field);
                        names.add("transform " + field);
                    }
                    case 5 -> {
                        steps.add(b -> b.addIfMissingStatic(field, new Dynamic<>(TestOps.INSTANCE, value)));
                        model.set(field, value, true, "batch addIfMissing(" + field + ")");
                        names.add("addIfMissingStatic " + field + " " + value);
                    }
                    default -> {
                        final Object size = model.data instanceof Map<?, ?> ? sizeOf(model.data) : 0;
                        steps.add(b -> b.addIfMissing(field, d -> d.createInt((Integer) sizeOf(d.value()))));
                        model.set(field, size, true, "batch addIfMissing(" + field + ")");
                        names.add("addIfMissing " + field + " size");
                    }
                }
            }
            final String label = "seed " + seed + " case " + i + " " + names + " on " + input;
            final String before = input.toString();

            final BatchTransform<Object> batch = new BatchTransform<>(TestOps.INSTANCE);
            steps.forEach(step -> step.accept(batch));
            final WarningRecorder direct = new WarningRecorder();
            final Object result = RuleWarnings.callWith(direct,
                    () -> batch.apply(new Dynamic<>(TestOps.INSTANCE, input)).value());

            final TypeRewriteRule rule = Rules.batch(TestOps.INSTANCE, b -> steps.forEach(step -> step.accept(b)));
            final WarningRecorder viaRule = new WarningRecorder();
            final Typed<?> typed = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(TestOps.INSTANCE, input));
            final Object ruleResult = RuleWarnings.callWith(viaRule, () -> rule.apply(typed));

            assertThat(result.toString()).as("data: " + label).isEqualTo(model.data.toString());
            assertThat(direct.warnings()).as("warnings: " + label).isEqualTo(model.warnings);
            assertThat(((Dynamic<?>) ((Typed<?>) ruleResult).value()).value().toString()).as("rule: " + label)
                    .isEqualTo(model.data.toString());
            assertThat(viaRule.warnings()).as("rule warnings: " + label).isEqualTo(model.warnings);
            assertThat(batch.size()).isEqualTo(count);
            assertThat(batch.diagnosticFieldOperations()).hasSize(count);
            assertThat(input.toString()).as("input untouched: " + label).isEqualTo(before);
        }
    }
}
