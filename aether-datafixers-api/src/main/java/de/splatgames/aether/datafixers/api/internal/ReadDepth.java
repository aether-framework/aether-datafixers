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
 * Counts how deep the codecs of this library read lists and maps on the current thread, and keeps the refusal of a
 * limit until the outermost read or decode of the thread ends.
 *
 * <p>A codec reads a nested list or map by calling the codec of its elements or fields, so each level of the data
 * uses frames of the stack of the thread. The codecs of this library that read the elements of a list or the value of
 * a field call {@link #enter()} and {@link #check(Scope)} before they read and {@link #leave(Scope)} after it. A read
 * deeper than {@link #MAX_DEPTH} levels returns an error result instead of reading further. The limit lies well below
 * the depth at which the default stack of a thread ends for the common codecs of the library. Codecs that wrap each
 * level in many more codecs can run out of stack before it, and then get an error result, as the next paragraph
 * describes.</p>
 *
 * <p>If the stack of the thread still ends before that depth, because the thread has a smaller stack than the
 * default or the codecs use many frames for each level, the outermost read returns an error result in place of the
 * {@link StackOverflowError} ({@link #recover()}). This is a last resort, not a limit: a stack that ends can also end
 * inside other code that runs at that moment, such as the first use of a class, which then stays unusable. Threads
 * that read untrusted data should have at least the default stack.</p>
 *
 * <p>A refusal for a limit, here, in {@link SharedReads} or in a recursive type, is kept by {@link #refuse(String)}
 * while a read or a codec that reads several values runs ({@link #hold()}). While it is kept, every later read of a
 * list or field returns it, and the codecs that try a second way after the first one failed, such as
 * {@code Codecs.either} and {@code Codec.orElse}, return it instead of trying the other way, so that data beyond a
 * limit never decodes to another value.</p>
 *
 * <h2>The end of the outermost read</h2>
 * <p>The state of the thread belongs to the outermost {@link Scope} that is open, and ends with it. No counter decides
 * which scope is the outermost: the state keeps the outermost scope itself. The {@code finally} block of each codec
 * first sets {@link Scope#ended} and then calls {@link #leave(Scope)} or {@link #release(Scope)}. Setting a field
 * needs no new frame of the stack, so it happens also when the stack ends and the call after it fails. Every start of
 * a scope ({@link #enter()}, {@link #hold()}) finds an outermost scope that ended as no scope at all, and starts a
 * new read with an empty state: the depth, the kept refusal and the counts of {@link SharedReads} of a read that a
 * {@link StackOverflowError} left without its cleanup never reach the next read of the thread.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>The state belongs to one thread, and so does each {@link Scope}.</p>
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
     * Starts a read one level deeper. Each call must be followed by a {@code finally} block whose first statement
     * sets {@link Scope#ended} of the returned scope and that then calls {@link #leave(Scope)}.
     *
     * @return the scope of this read; its {@linkplain Scope#depth() depth} is 1 for the first level of a read
     */
    @NotNull
    public static Scope enter() {
        final State state = STATE.get();
        final boolean outermost = state.startsRead();
        final Scope read = new Scope(++state.depth, outermost);
        if (outermost) {
            state.outer = read; // The last step: only a scope that its codec ends is recorded
        }
        return read;
    }

    /**
     * Returns why a read must not read: the kept refusal, or the depth error beyond {@link #MAX_DEPTH}, which is then
     * kept.
     *
     * @param read the scope that {@link #enter()} returned for this read; must not be {@code null}
     * @return the message for the error result, or {@code null} if the read may read
     */
    @Nullable
    public static String check(@NotNull final Scope read) {
        final String refusal = STATE.get().refusal;
        if (refusal != null) {
            return refusal;
        }
        return read.depth > MAX_DEPTH ? refuse(tooDeep()) : null;
    }

    /**
     * Keeps and returns the refusal for a stack that ended, for the outermost read that caught the
     * {@link StackOverflowError}.
     *
     * @return the message for the error result; never {@code null}
     */
    @NotNull
    public static String recover() {
        return refuse(noStack());
    }

    /**
     * Ends the read that {@link #enter()} started, and sets the depth of the thread to the depth around it.
     *
     * <p>The depth is set, not lowered by one: a {@link StackOverflowError} can stop the {@code finally} block of a
     * deeper read before it called this method, and the read around it still leaves the right depth. The outermost
     * scope of the thread empties the state.</p>
     *
     * @param read the scope that {@link #enter()} returned; must not be {@code null}
     */
    public static void leave(@NotNull final Scope read) {
        read.ended = true; // Also for a caller that did not set it
        final State state = STATE.get();
        if (read.outermost) {
            state.clear();
            return;
        }
        state.depth = read.depth - 1;
    }

    /**
     * Starts a codec that reads several values or tries several ways, so that a refusal in one of them is kept for
     * the others. Each call must be followed by a {@code finally} block whose first statement sets
     * {@link Scope#ended} of the returned scope and that then calls {@link #release(Scope)}.
     *
     * @return the scope of this codec; never {@code null}
     */
    @NotNull
    public static Scope hold() {
        final State state = STATE.get();
        final boolean outermost = state.startsRead();
        final Scope hold = new Scope(0, outermost);
        if (outermost) {
            state.outer = hold; // The last step: only a scope that its codec ends is recorded
        }
        return hold;
    }

    /**
     * Ends the codec that {@link #hold()} started. The outermost scope of the thread empties the state, also what
     * reads inside it could not end because the stack ran out in their {@code finally} blocks.
     *
     * @param hold the scope that {@link #hold()} returned; must not be {@code null}
     */
    public static void release(@NotNull final Scope hold) {
        hold.ended = true; // Also for a caller that did not set it
        if (hold.outermost) {
            STATE.get().clear();
        }
    }

    /**
     * Keeps the refusal of a limit while a read or hold runs, and returns the refusal that is kept. The first refusal
     * stays: a later one returns the earlier message.
     *
     * @param message the message of the refusal
     * @return the kept message, or {@code message} if no read or hold runs; never {@code null}
     */
    @NotNull
    public static String refuse(@NotNull final String message) {
        final State state = STATE.get();
        if (!state.open()) {
            return message;
        }
        if (state.refusal == null) {
            state.refusal = message;
        }
        return state.refusal;
    }

    /**
     * Returns the refusal that is kept for the reads that run on this thread.
     *
     * @return the message, or {@code null} if no limit refused a read of the scope that is open
     */
    @Nullable
    public static String refusal() {
        final State state = STATE.get();
        return state.open() ? state.refusal : null;
    }

    /**
     * Returns whether no read, hold, refusal or scope of {@link SharedReads} is left on this thread.
     *
     * <p>After a {@link StackOverflowError} that also stopped the cleanup of the outermost scope, this returns
     * {@code false} until the next read of the thread starts and empties the state.</p>
     *
     * @return {@code true} outside of all reads
     */
    public static boolean idle() {
        final State state = STATE.get();
        return !state.open() && state.depth == 0 && state.refusal == null && !SharedReads.active();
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
     * One read of a list or field ({@link #enter()}) or one codec that reads several values ({@link #hold()}) on one
     * thread.
     *
     * <p><b>Internal:</b> this class is no API and can change in every release.</p>
     */
    @ApiStatus.Internal
    public static final class Scope {

        /**
         * Whether the codec of this scope has reached its {@code finally} block. The codec sets it as the first
         * statement there, before it calls {@link #leave(Scope)} or {@link #release(Scope)}: a field write needs no
         * new frame of the stack and so is done also when the stack ends and the call after it fails.
         */
        public boolean ended;

        /** The depth of the read, or 0 for a hold. */
        private final int depth;

        /** Whether this is the outermost scope of the thread, which owns the state. */
        private final boolean outermost;

        private Scope(final int depth, final boolean outermost) {
            this.depth = depth;
            this.outermost = outermost;
        }

        /**
         * Returns the depth of the read.
         *
         * @return the depth, 1 for the first level of lists and maps, or 0 for a scope of {@link #hold()}
         */
        public int depth() {
            return this.depth;
        }
    }

    /**
     * The outermost scope, the depth and the kept refusal of one thread.
     */
    private static final class State {

        /** The outermost scope of the read that runs, or {@code null}. */
        @Nullable
        private Scope outer;

        /** The depth of the reads that run. */
        private int depth;

        /** The kept refusal, or {@code null}. */
        @Nullable
        private String refusal;

        /**
         * Tells whether an outermost scope is open: recorded and not yet in its {@code finally} block.
         *
         * @return {@code true} inside a read or hold
         */
        boolean open() {
            return this.outer != null && !this.outer.ended;
        }

        /**
         * Tells whether a new scope is the outermost one, and if so, empties what an earlier read left.
         *
         * @return {@code true} if no outermost scope is open
         */
        boolean startsRead() {
            if (open()) {
                return false;
            }
            clear();
            return true;
        }

        /**
         * Empties the state and the scope of {@link SharedReads}: the outermost read or hold has ended.
         */
        void clear() {
            this.outer = null;
            this.depth = 0;
            this.refusal = null;
            SharedReads.reset();
        }
    }
}
