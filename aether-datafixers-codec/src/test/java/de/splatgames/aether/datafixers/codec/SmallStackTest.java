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
package de.splatgames.aether.datafixers.codec;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.internal.Conversions;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Converts and copies data as deep as the limits allow on a thread with a small stack. Every walk over data keeps
 * its own stack, so that it needs the same part of the Java stack for every depth.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Deep data on a thread with a small stack")
class SmallStackTest {

    private static final int MAX_DEPTH = Conversions.MAX_DEPTH;

    /**
     * The stack of the thread: 64 KiB, which the JVM raises to the smallest stack it gives a thread.
     */
    private static final long STACK = 64L * 1024;

    /**
     * Nests lists and maps by turns, {@code depth} levels in all, around the number 1.
     */
    private static Object nested(final DynamicOps<Object> ops, final int depth) {
        Object value = ops.createInt(1);
        for (int i = 0; i < depth; i++) {
            value = i % 2 == 0
                    ? ops.createList(Stream.of(value))
                    : ops.createMap(Stream.of(Pair.of(ops.createString("x"), value)));
        }
        return value;
    }

    /**
     * Counts the lists around the innermost value, without recursion.
     */
    private static int depthOf(final Object value) {
        int depth = 0;
        Object current = value;
        while (current instanceof List<?> list) {
            current = list.get(0);
            depth++;
        }
        return depth;
    }

    /**
     * Runs an action on a new thread with a small stack and rethrows what it throws.
     */
    private static void onSmallStack(final Runnable action) throws InterruptedException {
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                action.run();
            } catch (final Throwable e) {
                thrown.set(e);
            }
        }, "small-stack", STACK);
        thread.start();
        thread.join();
        if (thrown.get() != null) {
            throw new AssertionError("failed on a small stack", thrown.get());
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("a conversion to every other format and a copy within the format reach MAX_DEPTH")
    void conversions(final Format source) throws InterruptedException {
        final Object tree = nested(source.ops(), MAX_DEPTH);

        onSmallStack(() -> {
            for (final Format target : Format.values()) {
                assertThat(target.ops().convertTo(source.ops(), tree)).as(source + " to " + target).isNotNull();
            }
            assertThat(source.ops().mergeToList(source.ops().emptyList(), nested(source.ops(), MAX_DEPTH - 1))
                    .isSuccess()).isTrue();
        });
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("data deeper than MAX_DEPTH is an IllegalArgumentException, not a StackOverflowError")
    void deeper(final Format source) throws InterruptedException {
        final Object tree = nested(source.ops(), MAX_DEPTH * 20);

        onSmallStack(() -> {
            for (final Format target : Format.values()) {
                assertThatThrownBy(() -> target.ops().convertTo(source.ops(), tree))
                        .as(source + " to " + target).isInstanceOf(IllegalArgumentException.class);
            }
        });
    }

    @Test
    @DisplayName("wrap and unwrap of SnakeYamlOps reach MAX_DEPTH, also with a list as the key of a map")
    void snakeYaml() throws InterruptedException {
        Object value = 1;
        for (int i = 0; i < MAX_DEPTH - 1; i++) {
            final List<Object> list = new ArrayList<>();
            list.add(value);
            value = list;
        }
        final Map<Object, Object> keyed = new LinkedHashMap<>();
        keyed.put(value, 1);
        final Object deep = value;

        onSmallStack(() -> {
            assertThat(depthOf(SnakeYamlOps.unwrap(SnakeYamlOps.wrap(deep)))).isEqualTo(MAX_DEPTH - 1);
            final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(keyed);
            assertThat(wrapped.keySet().iterator().next()).asString().startsWith("[[[").endsWith("]]]");
        });
    }
}
