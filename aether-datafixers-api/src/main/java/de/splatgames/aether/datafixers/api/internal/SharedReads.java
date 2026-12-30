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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Checks data whose lists and maps can occur in several places before a codec reads it.
 *
 * <p>A codec reads a list or map once for each of its places and builds a value for each of them. In a format whose
 * data can put one list or map into several places, such as YAML aliases loaded by SnakeYAML, a short input can
 * stand for far more places than it has values. The operations of such a format implement {@link Source}.
 * {@code Decoder.parse} and the codecs of this library that read the elements of a list or the fields of a map call
 * {@link #enter(DynamicOps, Object)} before they read, and the operations count the input before anything is
 * built.</p>
 *
 * <p>The reads and parses on one thread share one scope, from the outermost to its end. A read or parse inside a
 * read or parse that was not refused reads a part of its input, which the count already covered, and is not counted
 * again; it costs a look at the scope and two counters. Reads that follow each other without an enclosing parse are
 * each counted: a direct {@code decode} of a record codec counts its map once for each field.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>A scope belongs to one thread and ends with the outermost read or parse of that thread.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class SharedReads {

    /**
     * The scope of the reads and parses that run on this thread, or none.
     */
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    /**
     * The read or parse for operations whose data never shares a list or map: it checks nothing.
     */
    private static final SharedReads NONE = new SharedReads(null, null, false);

    /**
     * The scope that this read or parse belongs to, or {@code null} for {@link #NONE}.
     */
    @Nullable
    private final Scope scope;

    /**
     * Why the input must not be read, or {@code null}.
     */
    @Nullable
    private final String refusal;

    /**
     * Whether this is a read or parse that was not refused, so that reads inside it read parts of a counted input.
     */
    private final boolean reading;

    private SharedReads(@Nullable final Scope scope, @Nullable final String refusal, final boolean reading) {
        this.scope = scope;
        this.refusal = refusal;
        this.reading = reading;
    }

    /**
     * Starts a parse or the read of a list or map by a codec, and counts the input if the operations can share lists
     * and maps and the read is not inside another read or parse that was not refused. Each call must be followed by
     * {@link #leave()} on the returned object, in a {@code finally} block.
     *
     * @param ops   the operations of the input's format, must not be {@code null}
     * @param input the value that the codec reads, must not be {@code null}
     * @param <T>   the type of the input
     * @return the read, whose {@link #refusal()} tells whether the input may be read; never {@code null}
     * @throws NullPointerException if {@code ops} or {@code input} is {@code null}
     */
    @NotNull
    @SuppressWarnings("unchecked")
    public static <T> SharedReads enter(@NotNull final DynamicOps<T> ops, @NotNull final T input) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        Preconditions.checkNotNull(input, "input must not be null");
        if (!(ops instanceof Source<?>)) {
            return NONE;
        }
        final Scope current = CURRENT.get();
        if (current != null && current.reading > 0) {
            // Inside a read that passed: a part of a counted input
            current.open++;
            current.reading++;
            return current.inner;
        }
        final Scope scope = current != null ? current : new Scope();
        if (current == null) {
            CURRENT.set(scope);
        }
        scope.open++;
        final String refusal;
        try {
            refusal = ((Source<T>) ops).refuseRead(input);
        } catch (final RuntimeException | Error e) {
            scope.end(); // No leave follows a failed enter
            throw e;
        }
        if (refusal != null) {
            return new SharedReads(scope, refusal, false);
        }
        scope.reading++;
        return scope.inner;
    }

    /**
     * Returns why the input must not be read.
     *
     * @return the message for the error result, or {@code null} if the input may be read
     */
    @Nullable
    public String refusal() {
        return this.refusal;
    }

    /**
     * Ends this read or parse; the scope ends with the outermost one.
     */
    public void leave() {
        if (this.scope == null) {
            return;
        }
        if (this.reading) {
            this.scope.reading--;
        }
        this.scope.end();
    }

    /**
     * The reads and parses on one thread, from the outermost to its end.
     */
    private static final class Scope {

        /**
         * The read or parse that was not refused, shared by all of them in this scope: it holds no state of its own.
         */
        private final SharedReads inner = new SharedReads(this, null, true);

        /**
         * The reads and parses of this scope that have not ended.
         */
        private int open;

        /**
         * The reads and parses of this scope that were not refused and have not ended.
         */
        private int reading;

        /**
         * Ends one read or parse, and the scope with the last.
         */
        void end() {
            if (--this.open == 0) {
                this.reading = 0;
                CURRENT.remove();
            }
        }
    }

    /**
     * The operations of a format whose data can put one list or map into several places.
     *
     * <p><b>Internal:</b> implemented by operations of this library; no API.</p>
     *
     * @param <T> the type of the data
     * @author Erik Pförtner
     * @since 1.0.0
     */
    @ApiStatus.Internal
    public interface Source<T> {

        /**
         * Counts, before a codec reads it, the values of the input at all its places.
         *
         * @param input the value that a codec reads, must not be {@code null}
         * @return the message for the error result if the input must not be read, or {@code null}
         */
        @Nullable
        String refuseRead(@NotNull T input);
    }
}
