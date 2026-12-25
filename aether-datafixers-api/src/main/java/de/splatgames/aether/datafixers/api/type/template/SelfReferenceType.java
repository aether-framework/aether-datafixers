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
 * @param <A> the Java type of the recursive type
 * @see TypeFamily#recursive(String, java.util.function.Function)
 * @since 1.0.0
 */
final class SelfReferenceType<A> implements Type<A> {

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
                return target().codec().encode(input, ops, prefix);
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
                return target().codec().decode(ops, input);
            }
        };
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
