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

import de.splatgames.aether.datafixers.api.testsupport.WarningRecorder;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

/**
 * Tests for {@link RuleWarnings}: a warning goes to the context of the innermost {@code callWith} on the same thread,
 * the previous context comes back afterwards, also after an exception, and other threads do not see it.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("RuleWarnings")
class RuleWarningsTest {

    @Test
    @DisplayName("a warning reaches the context of callWith, and callWith returns the result of the action")
    void warningReachesTheContext() {
        final WarningRecorder context = new WarningRecorder();

        final String result = RuleWarnings.callWith(context, () -> {
            RuleWarnings.warn("first");
            RuleWarnings.warn("second {} stays");
            return "done";
        });

        assertThat(result).isEqualTo("done");
        assertThat(context.warnings()).containsExactly("first", "second {} stays");
    }

    @Test
    @DisplayName("a nested callWith takes the warnings, and the outer context gets the later ones again")
    void nestedContexts() {
        final WarningRecorder outer = new WarningRecorder();
        final WarningRecorder inner = new WarningRecorder();

        RuleWarnings.callWith(outer, () -> {
            RuleWarnings.warn("outer 1");
            RuleWarnings.callWith(inner, () -> {
                RuleWarnings.warn("inner");
                return null;
            });
            RuleWarnings.warn("outer 2");
            return null;
        });

        assertThat(outer.warnings()).containsExactly("outer 1", "outer 2");
        assertThat(inner.warnings()).containsExactly("inner");
    }

    @Test
    @DisplayName("the previous context comes back after an exception in the action")
    void restoredAfterException() {
        final WarningRecorder outer = new WarningRecorder();
        final WarningRecorder failing = new WarningRecorder();

        RuleWarnings.callWith(outer, () -> {
            assertThatIllegalStateException().isThrownBy(() -> RuleWarnings.callWith(failing, () -> {
                throw new IllegalStateException("boom");
            }));
            RuleWarnings.warn("after");
            return null;
        });

        assertThat(outer.warnings()).containsExactly("after");
        assertThat(failing.warnings()).isEmpty();
    }

    @Test
    @DisplayName("another thread does not write into the context of this thread")
    void threadsAreSeparate() throws InterruptedException {
        final WarningRecorder mine = new WarningRecorder();
        final CountDownLatch inside = new CountDownLatch(1);
        final CountDownLatch written = new CountDownLatch(1);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread other = new Thread(() -> {
            try {
                inside.await();
                final WarningRecorder theirs = new WarningRecorder();
                RuleWarnings.callWith(theirs, () -> {
                    RuleWarnings.warn("theirs");
                    return null;
                });
                assertThat(theirs.warnings()).containsExactly("theirs");
            } catch (final Throwable e) {
                failure.set(e);
            } finally {
                written.countDown();
            }
        });
        other.start();

        RuleWarnings.callWith(mine, () -> {
            inside.countDown();
            try {
                written.await();
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            RuleWarnings.warn("mine");
            return null;
        });
        other.join();

        assertThat(failure.get()).isNull();
        assertThat(mine.warnings()).containsExactly("mine");
    }

    @Test
    @DisplayName("null arguments are rejected with their names")
    @SuppressWarnings("NullAway") // passes null on purpose
    void rejectsNull() {
        assertThatNullPointerException().isThrownBy(() -> RuleWarnings.callWith(null, () -> 1))
                .withMessage("context must not be null");
        assertThatNullPointerException().isThrownBy(() -> RuleWarnings.callWith(new WarningRecorder(), null))
                .withMessage("action must not be null");
        assertThatNullPointerException().isThrownBy(() -> RuleWarnings.warn(null))
                .withMessage("message must not be null");
    }

    @Test
    @DisplayName("Rules.log passes the message and the type to the given function, then runs the inner rule")
    void logPassesTheMessage() {
        final List<String> lines = new ArrayList<>();
        final TypeRewriteRule rule = Rules.log("renaming", Rules.noop(), lines::add);
        final Typed<String> input = new Typed<>(Type.STRING, "x");

        assertThat(rule.rewrite(input.type(), input)).containsSame(input);
        assertThat(lines).containsExactly("[Rule] renaming on type: " + input.type().describe());
    }
}
