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
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The type returned by {@link Type#optional(Type)}.
 *
 * <p>Only a missing value is empty; a value that is there has to fit the element. What counts as missing depends on
 * the element. An element that declares only fields of an object (fields, optional fields, tagged choices, and
 * products, named and optional types of them) is a part of that object: it is missing while the object is
 * {@link DynamicOps#empty()} or contains none of the fields it declares. Any other element is missing only while the
 * value is {@link DynamicOps#empty()}, as for {@link Codecs#optional(Codec)}.</p>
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
        final Codec<Optional<A>> optional = Codecs.optional(this.elementType.codec());
        // Asked here and not in the constructor: a recursive element knows its declared type only after its definition
        final Set<String> names = fieldNames(this.elementType);
        if (names == null) {
            return optional;
        }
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
            public <T> DataResult<T> encode(@NotNull final Optional<A> input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                return optional.encode(input, ops, prefix);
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
            public <T> DataResult<Pair<Optional<A>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                               @NotNull final T input) {
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(input, "input must not be null");
                // A part of an object is missing while the object has none of its fields; anything else must fit
                if (ops.isMap(input) && names.stream().noneMatch(name -> ops.has(input, name))) {
                    return DataResult.success(Pair.of(Optional.empty(), input));
                }
                return optional.decode(ops, input);
            }
        };
    }

    /**
     * Returns the names of the fields that a part of an object declares.
     *
     * @param type the type of the part, must not be {@code null}
     * @return the names in declaration order, or {@code null} if the type reads anything other than declared fields
     */
    @Nullable
    private static Set<String> fieldNames(@NotNull final Type<?> type) {
        final Set<String> names = new LinkedHashSet<>();
        return collectFieldNames(type, names) ? names : null;
    }

    /**
     * Adds the names of the fields that a part of an object declares.
     *
     * @param type  the type of the part, must not be {@code null}
     * @param names receives the names, must not be {@code null}
     * @return {@code true} if the type reads only declared fields of an object
     */
    private static boolean collectFieldNames(@NotNull final Type<?> type, @NotNull final Set<String> names) {
        final Type<?> declared = type.declaredType();
        if (declared instanceof Type.FieldType<?> field) {
            names.add(field.name());
            return true;
        }
        if (declared instanceof Type.OptionalFieldType<?> field) {
            names.add(field.name());
            return true;
        }
        if (declared instanceof Type.TaggedChoiceType choice) {
            names.add(choice.tagField());
            return true;
        }
        if (declared instanceof ProductType<?, ?> || declared instanceof OptionalType<?>) {
            for (final Type<?> child : declared.children()) {
                if (!collectFieldNames(child, names)) {
                    return false;
                }
            }
            return true;
        }
        return false;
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
