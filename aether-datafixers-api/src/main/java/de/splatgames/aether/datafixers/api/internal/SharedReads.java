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
 * <p>Each codec sets {@link #ended} of its read or parse before it calls {@link #leave()} in its {@code finally}
 * block. When the stack has run out so far that the {@code leave()} of the outermost read cannot run, the next read
 * or parse of the thread finds the outermost one ended, forgets its scope and state through {@link ReadDepth}, and
 * starts as the outermost one of a new read.</p>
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
    private static final SharedReads NONE = new SharedReads(null, null, false, false);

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

    /**
     * Whether this is the outermost scope of the thread, whose end empties the state of the thread.
     */
    private final boolean outermost;

    /**
     * Whether the codec that opened this scope has ended it. The codec sets it first in its {@code finally} block, by
     * a field write that needs no frame of the stack, so that it holds also when the stack has no room left for
     * {@link #leave()}; the next scope of the thread then finds the ended outermost scope and starts a new read.
     */
    public boolean ended;

    private SharedReads(@Nullable final Scope scope, @Nullable final String refusal, final boolean reading,
                        final boolean outermost) {
        this.scope = scope;
        this.refusal = refusal;
        this.reading = reading;
        this.outermost = outermost;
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
        final boolean outermost = ReadDepth.startsRead();
        if (!(ops instanceof Source<?>)) {
            return outermost ? outermost() : NONE;
        }
        final Scope scope = Scope.current(outermost);
        final SharedReads read;
        if (scope.reading == 0) {
            final String refusal;
            try {
                refusal = scope.tally((Source<T>) ops).refuseRead(input);
            } catch (final RuntimeException | Error e) {
                // No leave follows a failed enter
                scope.end(outermost);
                if (outermost) {
                    ReadDepth.endRead();
                }
                throw e;
            }
            if (refusal != null) {
                ReadDepth.refuse(refusal);
                read = new SharedReads(scope, refusal, false, outermost);
            } else {
                scope.reading++;
                read = new SharedReads(scope, null, true, outermost);
            }
        } else {
            scope.reading++;
            read = new SharedReads(scope, null, true, outermost);
        }
        if (outermost) {
            ReadDepth.markOutermost(read); // The last step: only a scope that its codec can end is recorded
        }
        return read;
    }

    /**
     * Starts a parse, or the decode of a codec of this library that reads other codecs: opens the scope of the thread,
     * or joins the open one, without counting anything, so that the reads inside it add up in one tally. Each call
     * must be followed by {@link #leave()} on the returned object, in a {@code finally} block that first sets
     * {@link #ended}.
     *
     * @param ops the operations of the input's format, must not be {@code null}
     * @param <T> the type of the data
     * @return the parse, whose {@link #refusal()} is always {@code null}; never {@code null}
     * @throws NullPointerException if {@code ops} is {@code null}
     */
    @NotNull
    public static <T> SharedReads parse(@NotNull final DynamicOps<T> ops) {
        Preconditions.checkNotNull(ops, "ops must not be null");
        final boolean outermost = ReadDepth.startsRead();
        if (!(ops instanceof Source<?>)) {
            return outermost ? outermost() : NONE;
        }
        final SharedReads parse = new SharedReads(Scope.current(outermost), null, false, outermost);
        if (outermost) {
            ReadDepth.markOutermost(parse); // The last step: only a scope that its codec can end is recorded
        }
        return parse;
    }

    /**
     * Opens the outermost scope of a read for operations that are no {@link Source}, and forgets a scope of counts
     * that an earlier read could not end.
     */
    @NotNull
    private static SharedReads outermost() {
        CURRENT.remove();
        final SharedReads outer = new SharedReads(null, null, false, true);
        ReadDepth.markOutermost(outer);
        return outer;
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
        this.ended = true;
        if (this.scope != null) {
            if (this.reading) {
                this.scope.reading--;
            }
            this.scope.end(this.outermost);
        } else if (this.outermost) {
            CURRENT.remove(); // A scope that an inner read opened for other operations ends with the outermost one
        }
        if (this.outermost) {
            ReadDepth.endRead();
        }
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
         *
         * @param outermost whether this is the outermost scope of the thread, which starts a new scope
         * @return the scope
         */
        @NotNull
        static Scope current(final boolean outermost) {
            Scope scope = outermost ? null : CURRENT.get(); // The outermost scope starts afresh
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
         * Ends one read or parse, and the scope with the last of them or with the outermost one.
         *
         * @param outermost whether this is the outermost scope of the thread, which ends the scope also when an inner
         *                  read could not end it, as the stack of the thread ran out
         */
        void end(final boolean outermost) {
            if (--this.open == 0 || outermost) {
                this.open = 0;
                this.reading = 0;
                this.tallies.clear();
                CURRENT.remove();
            }
        }
    }

    /**
     * Returns the scope of this thread, for {@link ReadDepth}.
     *
     * @return the scope, or {@code null} if none is open
     */
    @Nullable
    static Object currentScope() {
        return CURRENT.get();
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
