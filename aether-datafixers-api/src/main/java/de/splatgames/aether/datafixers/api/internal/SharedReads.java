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

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Checks data whose lists and maps can occur in several places before a codec reads it.
 *
 * <p>A codec reads a list or map once for each of its places and builds a value for each of them. In a format whose
 * data can put one list or map into several places, such as YAML aliases loaded by SnakeYAML, a short input can
 * stand for far more places than it has values. The operations of such a format implement {@link Source}. The codecs
 * of this library that read the elements of a list or the value of a field call {@link #enter(DynamicOps, Object)}
 * before they read, and a {@link Tally} of the operations counts that list or value before anything is built.</p>
 *
 * <p>The reads on one thread share one scope, from the outermost to its end. A read inside a read that was not
 * refused reads a part of its input, which the count already covered, and is not counted again. {@code Codec.parse},
 * {@code Decoder.parse} and the {@code decode} of every codec of this library that reads other codecs, such as record
 * codecs, pairs, alternatives and lists, open the scope with {@link #parse(DynamicOps)} without counting anything
 * themselves, so that all reads of one parse or decode, such as the fields of a record, add up in one tally and are
 * refused together once their sum exceeds the limits. Only reads that code of an application starts one after another
 * without any of them each have a scope and a tally of their own.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>A scope belongs to one thread and ends with the outermost read or parse of that thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.3
 */
@ApiStatus.Internal
public final class SharedReads {

    /**
     * The scope of the reads and parses that run on this thread, or none.
     */
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    /**
     * The read for operations whose data never shares a list or map: it checks nothing.
     */
    private static final SharedReads NONE = new SharedReads(null, null, false);

    /**
     * The scope that this read belongs to, or {@code null} for {@link #NONE}.
     */
    @Nullable
    private final Scope scope;

    /**
     * Why the input must not be read, or {@code null}.
     */
    @Nullable
    private final String refusal;

    /**
     * Whether this read counts as a read inside which nothing is counted again.
     */
    private final boolean reading;

    private SharedReads(@Nullable final Scope scope, @Nullable final String refusal, final boolean reading) {
        this.scope = scope;
        this.refusal = refusal;
        this.reading = reading;
    }

    /**
     * Starts the read of a list or the value of a field by a codec, and counts the input if the operations can share
     * lists and maps and the read is not inside another read that was not refused. The count adds to the tally of the
     * scope, so that the reads of one parse are refused once their sum exceeds the limits. Each call must be followed
     * by {@link #leave()} on the returned object, in a {@code finally} block.
     *
     * @param ops   the operations of the input's format, must not be {@code null}
     * @param input the list or value that the codec reads, must not be {@code null}
     * @param <T>   the type of the data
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
        final Scope scope = Scope.current();
        if (scope.reading == 0) {
            final String refusal;
            try {
                refusal = scope.tally((Source<T>) ops).refuseRead(input);
            } catch (final RuntimeException | Error e) {
                scope.end(); // No leave follows a failed enter
                throw e;
            }
            if (refusal != null) {
                return new SharedReads(scope, refusal, false);
            }
        }
        scope.reading++;
        return new SharedReads(scope, null, true);
    }

    /**
     * Starts a parse, or the decode of a codec of this library that reads other codecs: opens the scope of the thread,
     * or joins the open one, without counting anything, so that the reads inside it add up in one tally. Each call must be followed by {@link #leave()} on the returned object,
     * in a {@code finally} block.
     *
     * @param ops the operations of the input's format, must not be {@code null}
     * @param <T> the type of the data
     * @return the parse, whose {@link #refusal()} is always {@code null}; never {@code null}
     * @throws NullPointerException if {@code ops} is {@code null}
     */
    @NotNull
    public static <T> SharedReads parse(@NotNull final DynamicOps<T> ops) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        if (!(ops instanceof Source<?>)) {
            return NONE;
        }
        return new SharedReads(Scope.current(), null, false);
    }

    /**
     * Tells why the input of this read must not be read.
     *
     * @return the message for the error result, or {@code null} if the input may be read
     */
    @Nullable
    public String refusal() {
        return this.refusal;
    }

    /**
     * Ends the read or parse that {@link #enter(DynamicOps, Object)} or {@link #parse(DynamicOps)} started. The
     * outermost one of the thread ends the scope and forgets what it counted.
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
     * The reads and parses of one thread, from the outermost to its end.
     */
    private static final class Scope {

        /**
         * The tallies of this scope, one for each operations whose data it counted.
         */
        private final Map<Source<?>, Tally<?>> tallies = new IdentityHashMap<>(2);

        /**
         * The reads and parses of this scope that have not ended.
         */
        private int open;

        /**
         * The reads of this scope that were not refused and have not ended.
         */
        private int reading;

        /**
         * Returns the scope of this thread, opened for one more read or parse, and creates it if there is none.
         */
        @NotNull
        static Scope current() {
            Scope scope = CURRENT.get();
            if (scope == null) {
                scope = new Scope();
                CURRENT.set(scope);
            }
            scope.open++;
            return scope;
        }

        /**
         * Returns the tally of this scope for the given operations, and creates it if there is none.
         */
        @NotNull
        @SuppressWarnings("unchecked")
        <T> Tally<T> tally(@NotNull final Source<T> source) {
            return (Tally<T>) this.tallies.computeIfAbsent(source, Source::newTally);
        }

        /**
         * Ends one read or parse, and the scope with the last of them.
         */
        void end() {
            if (--this.open == 0) {
                this.reading = 0;
                this.tallies.clear();
                CURRENT.remove();
            }
        }
    }

    /**
     * The operations of a format whose data can put one list or map into several places.
     *
     * @param <T> the type of the data
     */
    @ApiStatus.Internal
    public interface Source<T> {

        /**
         * Creates an empty tally for one scope of reads.
         *
         * @return a new tally; never {@code null}
         */
        @NotNull
        Tally<T> newTally();
    }

    /**
     * Counts the values that the reads of one scope would read at all places of their inputs.
     *
     * @param <T> the type of the data
     */
    @ApiStatus.Internal
    public interface Tally<T> {

        /**
         * Adds the values that a codec would read at all places of the input to the values of the earlier reads of
         * the scope, before it reads anything, and tells whether the input must not be read. Once it has refused an
         * input, the tally refuses every further input with the same message.
         *
         * @param input the list or value that a codec reads, must not be {@code null}
         * @return the message for the error result if the input must not be read, or {@code null}
         */
        @Nullable
        String refuseRead(@NotNull T input);
    }
}
