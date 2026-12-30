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

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.internal.ReadDepth;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The place inside a recursive type where the type refers to itself.
 *
 * <p>The target is only known after the definition has returned. This type therefore looks it up when it is used, and it
 * behaves like the target from then on: it has the same reference, the same children and an equivalent codec. Only its
 * description is its name, because the description of the target contains this type.</p>
 *
 * <p>Its codec counts on each thread how many self-references a read or write is inside. At
 * {@link TypeFamily#MAX_RECURSION_DEPTH} it returns an error instead of going deeper. If the stack of the thread runs
 * out before, the outermost self-reference turns the {@link StackOverflowError} into an error result.</p>
 *
 * <p>The count of a thread belongs to its outermost self-reference and ends with it, the same way as the state of
 * {@link ReadDepth}: the outermost self-reference marks the count as ended as the first step of its {@code finally}
 * block, and the next self-reference that finds the count ended starts a new one. A count that a
 * {@link StackOverflowError} left above zero, because the cleanup of the outermost self-reference could not run, so
 * never reaches the next read or write of the thread.</p>
 *
 * @param <A> the Java type of the recursive type
 * @see TypeFamily#recursive(String, java.util.function.Function)
 * @since 1.0.0
 */
final class SelfReferenceType<A> implements Type<A> {

    /**
     * The count of self-references that the codecs of the current thread are inside, for all recursive types.
     * The entry is removed when the outermost self-reference ends, so that no thread keeps it after its last read.
     */
    private static final ThreadLocal<Count> DEPTH = new ThreadLocal<>();

    /**
     * The name that is printed instead of the target.
     */
    private final String name;

    /**
     * The recursive type, or {@code null} until its definition has returned.
     */
    @Nullable
    private volatile Type<A> target;

    /**
     * Creates a reference to a type that is not defined yet.
     *
     * @param name the name for descriptions, must not be {@code null}
     */
    SelfReferenceType(@NotNull final String name) {
        this.name = Preconditions.checkNotNull(name, "name must not be null");
    }

    /**
     * Sets the type this reference stands for.
     *
     * @param type the recursive type, must not be {@code null}
     */
    @SuppressWarnings("unchecked")
    void define(@NotNull final Type<?> type) {
        this.target = (Type<A>) Preconditions.checkNotNull(type, "type must not be null");
    }

    /**
     * Returns the type this reference stands for.
     *
     * @return the recursive type, never {@code null}
     * @throws IllegalStateException if the definition of the recursive type has not returned yet
     */
    @NotNull
    private Type<A> target() {
        final Type<A> type = this.target;
        if (type == null) {
            throw new IllegalStateException("Recursive type accessed before initialization");
        }
        return type;
    }

    /**
     * {@inheritDoc}
     *
     * @return the reference of the recursive type, or a reference with the name until its definition has returned,
     * never {@code null}
     */
    @NotNull
    @Override
    public TypeReference reference() {
        final Type<A> type = this.target;
        return type == null || type == this ? new TypeReference(this.name) : type.reference();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The codec looks up the target for each value. Asking the target for its codec here would never end, because
     * that codec contains this one.</p>
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public Codec<A> codec() {
        return new Codec<>() {
            /**
             * {@inheritDoc}
             *
             * @param input {@inheritDoc}
             * @param ops {@inheritDoc}
             * @param prefix {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<T> encode(@NotNull final A input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                final Count count = enter();
                if (count == null) {
                    return DataResult.error(tooDeep());
                }
                final boolean outermost = count.depth == 1;
                try {
                    return target().codec().encode(input, ops, prefix);
                } catch (final StackOverflowError e) {
                    if (!outermost) {
                        throw e; // Without a call, which would need the stack that ran out
                    }
                    return DataResult.error(outOfStack());
                } finally {
                    if (outermost) {
                        count.ended = true; // First: a field write needs no stack, so a later enter() starts anew
                    }
                    leave(count, outermost);
                }
            }

            /**
             * {@inheritDoc}
             *
             * @param ops {@inheritDoc}
             * @param input {@inheritDoc}
             * @return {@inheritDoc}
             */
            @NotNull
            @Override
            public <T> DataResult<Pair<A, T>> decode(@NotNull final DynamicOps<T> ops,
                                                     @NotNull final T input) {
                final Count count = enter();
                if (count == null) {
                    return DataResult.error(tooDeep());
                }
                final boolean outermost = count.depth == 1;
                try {
                    return target().codec().decode(ops, input);
                } catch (final StackOverflowError e) {
                    if (!outermost) {
                        throw e; // Without a call, which would need the stack that ran out
                    }
                    return DataResult.error(outOfStack());
                } finally {
                    if (outermost) {
                        count.ended = true; // First: a field write needs no stack, so a later enter() starts anew
                    }
                    leave(count, outermost);
                }
            }
        };
    }

    /**
     * Counts one more self-reference on the current thread, unless the limit is reached.
     *
     * <p>A count that is {@linkplain Count#ended ended} belongs to no open self-reference: it is idle, or its
     * outermost self-reference marked it in its {@code finally} block and a {@link StackOverflowError} stopped the
     * cleanup after that. This call then starts a new count, so that it is the outermost self-reference of a new read
     * or write. Marking the count as open again is the last step, after everything that can throw.</p>
     *
     * <p>Each call that returns a count must be followed by a {@code finally} block that, for the outermost
     * self-reference, first sets {@link Count#ended} and then calls {@link #leave(Count, boolean)}.</p>
     *
     * @return the count of the thread, whose {@linkplain Count#depth depth} is 1 for the outermost self-reference;
     *     {@code null} if there are already {@link TypeFamily#MAX_RECURSION_DEPTH} self-references, in which case
     *     nothing was counted
     */
    @Nullable
    static Count enter() {
        Count count = DEPTH.get();
        if (count == null) {
            count = new Count();
            DEPTH.set(count);
        }
        if (count.ended) {
            count.depth = 0; // What a self-reference left whose cleanup could not run
        }
        if (count.depth >= TypeFamily.MAX_RECURSION_DEPTH) {
            return null;
        }
        count.depth++;
        count.ended = false; // The last step: only a count that its codec ends is open
        return count;
    }

    /**
     * Counts one self-reference less, and forgets the count of the thread when the outermost one ends.
     *
     * <p>The outermost self-reference forgets the count instead of counting down. After a
     * {@link StackOverflowError}, a deeper self-reference may have had no stack left to count down.</p>
     *
     * @param count     the count that {@link #enter()} returned
     * @param outermost whether it is the outermost self-reference of the thread
     */
    static void leave(@NotNull final Count count, final boolean outermost) {
        if (outermost) {
            count.ended = true; // Also for a caller that did not set it
            count.depth = 0;
            DEPTH.remove();
        } else {
            count.depth--;
        }
    }

    /**
     * Returns whether no count of self-references is left on this thread.
     *
     * <p>After a {@link StackOverflowError} that also stopped the cleanup of the outermost self-reference, this
     * returns {@code false} until the next self-reference of the thread starts and ends.</p>
     *
     * @return {@code true} outside of all reads and writes of recursive types
     */
    static boolean idle() {
        return DEPTH.get() == null;
    }

    /**
     * The count of self-references of one thread.
     */
    static final class Count {

        /**
         * Whether the outermost self-reference of this count has reached its {@code finally} block, or no
         * self-reference has started yet. The outermost self-reference sets it as the first statement there, before
         * it calls {@link #leave(Count, boolean)}: a field write needs no new frame of the stack and so is done also
         * when the stack ends and the call after it fails.
         */
        boolean ended = true;

        /** The number of self-references that are open. */
        int depth;
    }

    /**
     * Returns the message for a stack that ran out before {@link TypeFamily#MAX_RECURSION_DEPTH} was reached.
     *
     * <p>Only the outermost self-reference of a thread catches the {@link StackOverflowError}: the frames of all
     * deeper levels are gone by then, so there is room for the message, and one message describes the read or
     * write. Deeper self-references pass the error on.</p>
     *
     * <p>The refusal is kept by {@link ReadDepth#refuse(String)}, so that no other way of an either reads the data.</p>
     *
     * @return the message, never {@code null}
     */
    @NotNull
    private String outOfStack() {
        return ReadDepth.refuse("Recursive type '" + this.name + "' is nested too deeply for the stack of this thread");
    }

    /**
     * Returns the message for data that is nested too deeply. The refusal is kept by {@link ReadDepth#refuse(String)}.
     *
     * @return the message, never {@code null}
     */
    @NotNull
    private String tooDeep() {
        return ReadDepth.refuse("Recursive type '" + this.name + "' is nested deeper than "
                + TypeFamily.MAX_RECURSION_DEPTH + " levels");
    }

    /**
     * {@inheritDoc}
     *
     * @return the name of the recursive type, never {@code null}
     */
    @NotNull
    @Override
    public String describe() {
        return this.name;
    }

    /**
     * {@inheritDoc}
     *
     * @return the children of the recursive type, never {@code null}
     * @throws IllegalStateException if the definition of the recursive type has not returned yet
     */
    @NotNull
    @Override
    public List<Type<?>> children() {
        return target().children();
    }

    /**
     * {@inheritDoc}
     *
     * @return the declared type of the recursive type, never {@code null}
     * @throws IllegalStateException if the definition of the recursive type has not returned yet
     */
    @NotNull
    @Override
    public Type<?> declaredType() {
        final Type<A> type = target();
        return type == this ? this : type.declaredType();
    }

    /**
     * Returns the name of the recursive type.
     *
     * @return the name, never {@code null}
     */
    @NotNull
    @Override
    public String toString() {
        return this.name;
    }
}
