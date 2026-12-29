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
package de.splatgames.aether.datafixers.codec.rules;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.rewrite.RuleWarnings;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renames a field to a name that already holds a deep value. The rule compares the two values to decide whether it
 * warns; the trees of Jackson, Gson and SnakeYAML compare with recursion in {@code equals}, so the rule compares
 * without it, also on a thread with a small stack.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Renaming over a deep value on a thread with a small stack")
class RenameOverDeepValueTest {

    /**
     * The smallest stack that the JVM gives a thread; with 256 KB, the recursive comparison of some JVMs still fits,
     * and the test would not tell the two ways apart.
     */
    private static final long SMALL_STACK = 64L * 1024;

    private static final int DEPTH = 998;

    /**
     * Collects the warnings of a rule.
     */
    private static final class Warnings implements DataFixerContext {
        private final List<String> messages = new ArrayList<>();

        @Override
        public void info(@NotNull final String message, @Nullable final Object... args) {
            // not needed
        }

        @Override
        public void warn(@NotNull final String message, @Nullable final Object... args) {
            this.messages.add(message);
        }
    }

    static Stream<Arguments> formats() {
        return Stream.of(Arguments.of("Jackson", JacksonJsonOps.INSTANCE), Arguments.of("Gson", GsonOps.INSTANCE),
                Arguments.of("SnakeYAML", SnakeYamlOps.INSTANCE));
    }

    /**
     * Builds objects nested a number of levels deep in the format, with a text at the bottom.
     */
    private static <T> T nested(final DynamicOps<T> ops, final String leaf) {
        T value = ops.createString(leaf);
        for (int i = 0; i < DEPTH; i++) {
            value = ops.createMap(Stream.of(Pair.of(ops.createString("c"), value)));
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static List<String> renameOnSmallStack(final DynamicOps<?> formatOps, final String oldLeaf,
                                                   final String newLeaf) throws InterruptedException {
        final DynamicOps<Object> ops = (DynamicOps<Object>) formatOps;
        final Object data = ops.createMap(Stream.of(
                Pair.of(ops.createString("colorScheme"), nested(ops, newLeaf)),
                Pair.of(ops.createString("theme"), nested(ops, oldLeaf))));
        final TypeRewriteRule rule = Rules.renameField(ops, "colorScheme", "theme");
        final Typed<Dynamic<?>> input = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, data));
        final Warnings warnings = new Warnings();
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final AtomicReference<Optional<Typed<?>>> result = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                result.set(RuleWarnings.callWith(warnings, () -> rule.rewrite(input.type(), input)));
            } catch (final Throwable e) {
                thrown.set(e);
            }
        }, "small-stack", SMALL_STACK);
        thread.start();
        thread.join();

        assertThat(thrown.get()).as("nothing thrown on a thread with a small stack").isNull();
        final Dynamic<?> renamed = (Dynamic<?>) result.get().orElseThrow().value();
        assertThat(renamed.get("colorScheme")).isNull();
        assertThat(renamed.get("theme")).isNotNull();
        return warnings.messages;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("a deep value that differs at the bottom is replaced with a warning")
    void different(final String name, final DynamicOps<?> ops) throws InterruptedException {
        assertThat(renameOnSmallStack(ops, "old", "new")).singleElement().asString()
                .contains("'theme' already had another value");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    @DisplayName("an equal deep value is replaced without a warning")
    void equal(final String name, final DynamicOps<?> ops) throws InterruptedException {
        assertThat(renameOnSmallStack(ops, "same", "same")).isEmpty();
    }
}
