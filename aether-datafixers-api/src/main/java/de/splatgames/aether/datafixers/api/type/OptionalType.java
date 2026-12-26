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

package de.splatgames.aether.datafixers.api.type;

import com.google.common.base.Preconditions;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Optional;

/**
 * The type returned by {@link Type#optional(Type)}.
 *
 * <p>This class is immutable and thread-safe.</p>
 *
 * @param <A> the Java type of the element
 * @since 1.0.0
 */
final class OptionalType<A> implements Type<Optional<A>> {

    /**
     * The type of the value if there is one.
     */
    private final Type<A> elementType;

    /**
     * The reference built from the reference of the element.
     */
    private final TypeReference ref;

    /**
     * Creates an optional type.
     *
     * @param elementType the type of the value if there is one, must not be {@code null}
     */
    OptionalType(@NotNull final Type<A> elementType) {
        this.elementType = Preconditions.checkNotNull(elementType, "elementType must not be null");
        this.ref = new TypeReference("optional[" + elementType.reference().getId() + "]");
    }

    /**
     * Returns the type of the value if there is one.
     *
     * @return the element type, never {@code null}
     */
    @NotNull
    Type<A> elementType() {
        return this.elementType;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public TypeReference reference() {
        return this.ref;
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public Codec<Optional<A>> codec() {
        return Codecs.optional(this.elementType.codec());
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public String describe() {
        return "Optional<" + this.elementType.describe() + ">";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public List<Type<?>> children() {
        return List.of(this.elementType);
    }
}
