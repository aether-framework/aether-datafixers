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

package de.splatgames.aether.datafixers.api.type.template;

import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.internal.ReadDepth;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The count of self-references of a thread")
class SelfReferenceTypeTest {

    private static final TypeTemplate NODE = DSL.recursive("node", self ->
            DSL.and(DSL.field("value", DSL.string()), DSL.optionalField("next", self)));

    /**
     * The refusal of a write that refers to itself more than {@link TypeFamily#MAX_RECURSION_DEPTH} times.
     */
    private static final String RECURSION_REFUSED = "Recursive type 'node' is nested deeper than "
            + TypeFamily.MAX_RECURSION_DEPTH + " levels";

    /**
     * The outcomes of {@link #readsAndWritesAfterwards(Type)} on a thread without leftover state.
     */
    private static final List<String> AFTERWARDS = List.of("ok", "ok", ReadDepth.tooDeep(), RECURSION_REFUSED, "ok");

    private static Object chain(final int levels) {
        Map<String, Object> node = null;
        for (int i = 0; i < levels; i++) {
            final Map<String, Object> outer = new LinkedHashMap<>();
            outer.put("value", "v" + i);
            if (node != null) {
                outer.put("next", node);
            }
            node = outer;
        }
        return node;
    }

    private static Object value(final int levels) {
        Pair<String, Optional<Object>> node = null;
        for (int i = 0; i < levels; i++) {
            node = Pair.of("v" + i, Optional.ofNullable(node));
        }
        return node;
    }

    private static String outcome(final DataResult<?> result) {
        if (result.isSuccess()) {
            return "ok";
        }
        final String error = result.error().orElseThrow();
        for (final String refusal : List.of(ReadDepth.tooDeep(), RECURSION_REFUSED)) {
            if (error.endsWith(refusal)) {
                return refusal;
            }
        }
        return error;
    }

    /**
     * Reads and writes 100 levels, reads and writes two levels more than the limits allow, and reads 100 levels again.
     */
    private static List<String> readsAndWritesAfterwards(final Type<Object> type) {
        return List.of(
                outcome(type.read(new Dynamic<>(TestOps.INSTANCE, chain(100)))),
                outcome(type.write(value(100), TestOps.INSTANCE)),
                outcome(type.read(new Dynamic<>(TestOps.INSTANCE, chain(TypeFamily.MAX_RECURSION_DEPTH + 2)))),
                outcome(type.write(value(TypeFamily.MAX_RECURSION_DEPTH + 2), TestOps.INSTANCE)),
                outcome(type.read(new Dynamic<>(TestOps.INSTANCE, chain(100)))));
    }

    private static Object onThread(final Supplier<Object> action) throws InterruptedException {
        final AtomicReference<Object> outcome = new AtomicReference<>();
        final Thread thread = new Thread(() -> {
            try {
                outcome.set(action.get());
            } catch (final Throwable e) {
                outcome.set(e);
            }
        }, "self-reference");
        thread.start();
        thread.join();
        return outcome.get();
    }

    @Test
    @DisplayName("on a fresh thread, 100 levels are read and written and data beyond the limits is refused")
    @SuppressWarnings("unchecked")
    void freshThread() throws InterruptedException {
        final Type<Object> type = (Type<Object>) NODE.apply(TypeFamily.empty());

        final Object outcome = onThread(() -> List.of(readsAndWritesAfterwards(type), SelfReferenceType.idle()));

        assertThat(outcome).isEqualTo(List.of(AFTERWARDS, true));
    }

    @Test
    @DisplayName("a count whose outermost cleanup could not run does not reach the next read or write")
    @SuppressWarnings("unchecked")
    void outermostCleanupThatCouldNotRun() throws InterruptedException {
        final Type<Object> type = (Type<Object>) NODE.apply(TypeFamily.empty());

        final Object outcome = onThread(() -> {
            // What a StackOverflowError leaves when the cleanup of the outermost self-reference overflows as well:
            // the codec marked the count as ended, but leave() did not run, and the count stays at the limit
            final SelfReferenceType.Count outermost = SelfReferenceType.enter();
            for (int i = 1; i < TypeFamily.MAX_RECURSION_DEPTH; i++) {
                SelfReferenceType.enter();
            }
            outermost.ended = true;
            final boolean idleBefore = SelfReferenceType.idle();
            final int left = outermost.depth;
            final List<String> afterwards = readsAndWritesAfterwards(type);
            return List.of(idleBefore, left, afterwards, SelfReferenceType.idle());
        });

        assertThat(outcome).isEqualTo(List.of(false, TypeFamily.MAX_RECURSION_DEPTH, AFTERWARDS, true));
    }

    @Test
    @DisplayName("while the outermost self-reference is open, the count goes on and stops at the limit")
    void openCountGoesOn() throws InterruptedException {
        final Object outcome = onThread(() -> {
            final SelfReferenceType.Count outermost = SelfReferenceType.enter();
            final List<Object> depths = new ArrayList<>();
            for (int i = 1; i < TypeFamily.MAX_RECURSION_DEPTH; i++) {
                depths.add(SelfReferenceType.enter() == outermost);
            }
            final SelfReferenceType.Count beyond = SelfReferenceType.enter();
            final int atTheLimit = outermost.depth;
            outermost.ended = true;
            SelfReferenceType.leave(outermost, true);
            return List.of(depths.stream().allMatch(Boolean.TRUE::equals), atTheLimit, beyond == null,
                    SelfReferenceType.idle());
        });

        assertThat(outcome).isEqualTo(List.of(true, TypeFamily.MAX_RECURSION_DEPTH, true, true));
    }
}
