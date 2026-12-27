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


package de.splatgames.aether.datafixers.codec.testsupport;

import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs code on a thread with a small stack, so that a test sees whether the code needs a stack that grows with the
 * depth of its data.
 */
public final class SmallStack {

    /**
     * The stack size of the thread: a quarter of the usual size on 64-bit systems.
     */
    public static final long STACK_SIZE = 256 * 1024;

    private SmallStack() {
    }

    /**
     * Runs code on a new thread with {@link #STACK_SIZE} bytes of stack and rethrows what it throws.
     *
     * @param code the code; must not be {@code null}
     * @throws Throwable what the code threw, such as a {@link StackOverflowError}
     */
    public static void run(@NotNull final ThrowingRunnable code) throws Throwable {
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        final Thread thread = new Thread(null, () -> {
            try {
                code.run();
            } catch (final Throwable t) {
                thrown.set(t);
            }
        }, "small-stack", STACK_SIZE);
        thread.start();
        thread.join();
        if (thrown.get() != null) {
            throw thrown.get();
        }
    }

    /**
     * Code that may throw anything.
     */
    @FunctionalInterface
    public interface ThrowingRunnable {

        /**
         * Runs the code.
         *
         * @throws Throwable anything
         */
        void run() throws Throwable;
    }
}
