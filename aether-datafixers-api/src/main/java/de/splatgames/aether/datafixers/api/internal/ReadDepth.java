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

package de.splatgames.aether.datafixers.api.internal;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Counts how deep the codecs of this library read lists and maps on the current thread, and keeps a refusal of a limit
 * so that no alternative reads past it.
 *
 * <p>A codec reads a nested list or map by calling the codec of its elements or fields, so each level of the data
 * uses frames of the stack of the thread. The codecs of this library that read the elements of a list or the value of
 * a field call {@link #enter()} before they read and {@link #leave(int)} after it. A read deeper than {@link #MAX_DEPTH}
 * levels returns an error result instead of reading further. The limit lies well below the depth that the default
 * stack of a thread holds for the codecs of this library nested inside each other at each level.</p>
 *
 * <p>Any fixed limit can be beaten by codecs of an application that wrap each level in more codecs, and a thread with
 * a smaller stack than the default can reach the end of its stack first. Then the outermost read of a list or field
 * catches the {@link StackOverflowError} and returns an error result. This is a backstop only: the error can strike
 * inside code that cannot recover from it, such as the static initializer of a class, so such threads should not read
 * untrusted data that deep.</p>
 *
 * <p>A refusal of a limit, by depth, by the stack or by {@link SharedReads}, is kept until the outermost read of the
 * thread ends: every codec of this library that reads other codecs opens a scope of {@link SharedReads}, and the
 * outermost of them is the outermost read. While it is kept, every further read of a list or field returns it, and
 * codecs that try another alternative after an error, such as {@code either}, {@code orElse} and {@code optional},
 * return it unchanged instead of trying the next alternative.</p>
 *
 * <p>The state does not depend on a {@code finally} block having run to its end: when the stack runs out, the
 * cleanup of the outermost read can fail as well. The outermost scope is marked as ended by a field write in the
 * {@code finally} block of its codec, which needs no frame of the stack, and the next scope that finds no open
 * outermost scope, or an ended one, is the outermost one of a new read and starts with an empty state.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The depth and the refusal belong to one thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@ApiStatus.Internal
public final class ReadDepth {

    /**
     * The most levels of lists and maps that the codecs of this library read inside each other: {@value}.
     */
    public static final int MAX_DEPTH = 128;

    /**
     * The state of the reads of this thread.
     */
    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);

    private ReadDepth() {
        // static methods only
    }

    /**
     * Starts a read one level deeper. Each call must be followed by {@link #leave(int)}, in a {@code finally} block.
     *
     * @return the depth of this read, 1 for the outermost read of the thread
     */
    public static int enter() {
        return ++STATE.get().depth;
    }

    /**
     * Checks a read that {@link #enter()} started: a read deeper than {@link #MAX_DEPTH} levels is refused, and so is
     * every read after a refusal of a limit while the outermost read of the thread has not ended.
     *
     * @param depth the depth that {@link #enter()} returned
     * @return the message of the refusal, or {@code null} if the read may go on
     */
    @Nullable
    public static String check(final int depth) {
        final String refusal = STATE.get().refusal;
        if (refusal != null) {
            return refusal;
        }
        return depth > MAX_DEPTH ? refuse(tooDeep()) : null;
    }

    /**
     * Keeps and returns the refusal of a read whose stack ran out, for the outermost read of a list or field, which
     * caught the {@link StackOverflowError}.
     *
     * @return the message of the refusal; never {@code null}
     */
    @NotNull
    public static String recover() {
        return refuse(noStack());
    }

    /**
     * Ends the read that {@link #enter()} started: the depth becomes the one before it, also when an inner read
     * could not end, as the stack of the thread ran out in it.
     *
     * @param depth the depth that {@link #enter()} returned
     */
    public static void leave(final int depth) {
        STATE.get().depth = depth - 1;
    }

    /**
     * Tells whether no read is open on this thread: no outermost scope of {@link SharedReads} that has not ended,
     * no depth, no kept refusal and no scope of counts. After a read whose cleanup could not run, this is
     * {@code false} until the next read starts.
     *
     * @return whether the state of this thread is empty
     */
    public static boolean idle() {
        final State state = STATE.get();
        return (state.outer == null || state.outer.ended) && state.depth == 0 && state.refusal == null
                && SharedReads.currentScope() == null;
    }

    /**
     * Keeps the refusal of a limit, unless one is kept already. Outside of every read there is nothing to keep it
     * for.
     *
     * @param message the message of the refusal; must not be {@code null}
     * @return the kept refusal, which is the given one or an earlier one; never {@code null}
     */
    @NotNull
    public static String refuse(@NotNull final String message) {
        final State state = STATE.get();
        if (state.outer == null || state.outer.ended) {
            return message;
        }
        if (state.refusal == null) {
            state.refusal = message;
        }
        return state.refusal;
    }

    /**
     * Returns the kept refusal of a limit.
     *
     * @return the message of the refusal, or {@code null} if no limit was reached
     */
    @Nullable
    public static String refusal() {
        return STATE.get().refusal;
    }

    /**
     * Returns the message for a read deeper than {@link #MAX_DEPTH} levels.
     *
     * @return the message; never {@code null}
     */
    @NotNull
    public static String tooDeep() {
        return "Codecs read lists and maps nested deeper than " + MAX_DEPTH + " levels";
    }

    /**
     * Returns the message for a read whose nesting the stack of the thread could not hold.
     *
     * @return the message; never {@code null}
     */
    @NotNull
    public static String noStack() {
        return "Codecs read lists and maps nested deeper than the stack of the thread can hold";
    }

    /**
     * Tells whether a new scope of {@link SharedReads} is the outermost one of a new read: no outermost scope is
     * open, or the open one has ended without its cleanup. Then the state of the thread is emptied.
     *
     * @return whether the new scope is the outermost one
     */
    static boolean startsRead() {
        final State state = STATE.get();
        final SharedReads outer = state.outer;
        if (outer != null && !outer.ended) {
            return false;
        }
        state.outer = null;
        state.depth = 0;
        state.refusal = null;
        return true;
    }

    /**
     * Records the outermost scope of a new read, as the last step before {@link SharedReads} returns it, so that the
     * scope is recorded only if the codec that opened it can end it.
     *
     * @param outer the outermost scope; must not be {@code null}
     */
    static void markOutermost(@NotNull final SharedReads outer) {
        STATE.get().outer = outer;
    }

    /**
     * Empties the state of the thread at the end of the outermost read.
     */
    static void endRead() {
        final State state = STATE.get();
        state.outer = null;
        state.depth = 0;
        state.refusal = null;
    }

    /**
     * The open outermost scope, the depth and the kept refusal of one thread.
     */
    private static final class State {

        /**
         * The outermost scope of the open read, or {@code null}; ended if its cleanup could not run.
         */
        @Nullable
        private SharedReads outer;

        /**
         * The reads of lists and fields that have not ended.
         */
        private int depth;

        /**
         * The kept refusal of a limit, or {@code null}.
         */
        @Nullable
        private String refusal;
    }
}
