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
import de.splatgames.aether.datafixers.api.testsupport.WarningRecorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compares the old and the new value of a field that a rule writes over. Java maps and lists, like the trees of
 * Jackson, Gson and SnakeYAML, compare with recursion in {@code equals}; the rule compares without it.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Comparing the value that a rule writes over")
class FieldWritesCompareTest {

    /**
     * The smallest stack that the JVM gives a thread; with 256 KB, the recursive comparison of some JVMs still fits,
     * and the test would not tell the two ways apart.
     */
    private static final long SMALL_STACK = 64L * 1024;

    private static final int DEPTH = 998;

    /**
     * Returns maps nested a number of levels deep, with a leaf at the bottom.
     */
    private static Object nested(final int depth, final Object leaf) {
        Object value = leaf;
        for (int i = 0; i < depth; i++) {
            final Map<String, Object> map = new LinkedHashMap<>();
            map.put("c", value);
            final List<Object> list = new ArrayList<>();
            list.add(map);
            value = i % 2 == 0 ? map : list;
        }
        return value;
    }

    /**
     * Runs a comparison on a thread with a small stack and returns the warnings.
     */
    private static List<String> warningsOnSmallStack(final Object existing, final Object arriving) {
        final WarningRecorder warnings = new WarningRecorder();
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                RuleWarnings.callWith(warnings, () -> {
                    FieldWrites.warnIfReplaced("rule", "theme", new Dynamic<>(TestOps.INSTANCE, existing),
                            new Dynamic<>(TestOps.INSTANCE, arriving));
                    return null;
                });
            } catch (final Throwable e) {
                thrown.set(e);
            }
        }, "small-stack", SMALL_STACK);
        thread.start();
        try {
            thread.join();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
        assertThat(thrown.get()).as("nothing thrown on a thread with a small stack").isNull();
        return warnings.warnings();
    }

    @Test
    @DisplayName("deep values that differ at the bottom warn on a thread with a small stack")
    void deepDifferent() {
        assertThat(warningsOnSmallStack(nested(DEPTH, "old"), nested(DEPTH, "new"))).hasSize(1);
    }

    @Test
    @DisplayName("deep values that are equal do not warn on a thread with a small stack")
    void deepEqual() {
        assertThat(warningsOnSmallStack(nested(DEPTH, "same"), nested(DEPTH, "same"))).isEmpty();
    }

    @Test
    @DisplayName("the same object does not warn")
    void sameObject() {
        final Object value = nested(DEPTH, "same");

        assertThat(warningsOnSmallStack(value, value)).isEmpty();
    }

    @Test
    @DisplayName("equal values with more than MAX_COMPARED_VALUES values count as different")
    void largeValues() {
        final Supplier<Object> large = () -> {
            final List<Object> list = new ArrayList<>();
            for (int i = 0; i <= Rules.MAX_COMPARED_VALUES; i++) {
                list.add("v" + i);
            }
            return list;
        };

        assertThat(warningsOnSmallStack(large.get(), large.get())).hasSize(1);
    }

    @Test
    @DisplayName("maps with the same fields in another order are equal, maps with another field are not")
    void fieldOrder() {
        final Map<String, Object> first = new LinkedHashMap<>();
        first.put("a", 1);
        first.put("b", 2);
        final Map<String, Object> second = new LinkedHashMap<>();
        second.put("b", 2);
        second.put("a", 1);
        final Map<String, Object> third = new LinkedHashMap<>();
        third.put("a", 1);
        third.put("c", 2);

        assertThat(warningsOnSmallStack(first, second)).isEmpty();
        assertThat(warningsOnSmallStack(first, third)).hasSize(1);
    }
}
