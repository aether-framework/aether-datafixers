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
import de.splatgames.aether.datafixers.api.internal.ValueText;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The type returned by {@link Type#product(Type, Type)}.
 *
 * <p>All components of a product, nested products included, share one object. {@link Type#PASSTHROUGH} and
 * {@link Type.TaggedChoiceType} read that whole object, declared fields included. They are therefore written first, so
 * that the declared fields, which may have changed since, replace or remove their old copies. This also holds for
 * components inside a named or an optional type.</p>
 *
 * <p>A product therefore reads only an object: anything else is an error, also when every component may be absent.
 * It writes an object, also when every component is absent.</p>
 *
 * <p>This class is immutable and thread-safe.</p>
 *
 * @param <A> the Java type of the first component
 * @param <B> the Java type of the second component
 * @since 1.0.0
 */
final class ProductType<A, B> implements Type<Pair<A, B>> {

    /**
     * The type of the first component.
     */
    private final Type<A> first;

    /**
     * The type of the second component.
     */
    private final Type<B> second;

    /**
     * The reference built from the references of both components.
     */
    private final TypeReference ref;

    /**
     * Creates a product of two types.
     *
     * @param first  the type of the first component, must not be {@code null}
     * @param second the type of the second component, must not be {@code null}
     */
    ProductType(@NotNull final Type<A> first,
                @NotNull final Type<B> second) {
        this.first = Preconditions.checkNotNull(first, "first must not be null");
        this.second = Preconditions.checkNotNull(second, "second must not be null");
        this.ref = new TypeReference("(" + first.reference().getId() + " × " + second.reference().getId() + ")");
    }

    /**
     * Collects the components of a value in the order in which they are written.
     *
     * @param type    the type of the value, must not be {@code null}
     * @param value   the value, may be {@code null}
     * @param choices receives the components with a tagged choice type, must not be {@code null}
     * @param rest    receives the components with the passthrough type, must not be {@code null}
     * @param fields  receives all other components, must not be {@code null}
     */
    private static void collect(@NotNull final Type<?> type,
                                @Nullable final Object value,
                                @NotNull final List<Component> choices,
                                @NotNull final List<Component> rest,
                                @NotNull final List<Component> fields) {
        // An alias, such as a named type, writes what its declared type writes
        final Type<?> declared = type.declaredType();
        if (declared instanceof ProductType<?, ?> product && value instanceof Pair<?, ?> pair) {
            collect(product.first, pair.first(), choices, rest, fields);
            collect(product.second, pair.second(), choices, rest, fields);
        } else if (declared instanceof OptionalType<?> optional && value instanceof Optional<?> element
                && element.isPresent()) {
            collect(optional.elementType(), element.get(), choices, rest, fields);
        } else if (declared instanceof Type.TaggedChoiceType) {
            choices.add(new Component(type, value));
        } else if (declared == Type.PASSTHROUGH) {
            rest.add(new Component(type, value));
        } else {
            fields.add(new Component(type, value));
        }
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
    public Codec<Pair<A, B>> codec() {
        final Codec<Pair<A, B>> pair = Codecs.pair(this.first.codec(), this.second.codec());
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
            @SuppressWarnings("unchecked")
            public <T> DataResult<T> encode(@NotNull final Pair<A, B> input,
                                            @NotNull final DynamicOps<T> ops,
                                            @NotNull final T prefix) {
                Preconditions.checkNotNull(input, "input must not be null");
                Preconditions.checkNotNull(ops, "ops must not be null");
                Preconditions.checkNotNull(prefix, "prefix must not be null");

                // A product writes one object, also when all its parts are absent and write nothing
                final T target = prefix.equals(ops.empty()) ? ops.emptyMap() : prefix;
                final List<Component> components = new ArrayList<>();
                final List<Component> rest = new ArrayList<>();
                final List<Component> fields = new ArrayList<>();
                collect(ProductType.this, input, components, rest, fields);
                if (components.isEmpty() && rest.isEmpty()) {
                    return pair.encode(input, ops, target);
                }
                components.addAll(rest);
                components.addAll(fields);

                // Nested pairs in the new order: the pair codec makes sure that no component is dropped
                final int last = components.size() - 1;
                Codec<Object> codec = (Codec<Object>) components.get(last).type().codec();
                Object value = components.get(last).value();
                for (int i = last - 1; i >= 0; i--) {
                    final Component component = components.get(i);
                    codec = (Codec<Object>) (Codec<?>) Codecs.pair((Codec<Object>) component.type().codec(), codec);
                    value = Pair.of(component.value(), value);
                }
                // A product has at least two components, so the value is a pair here
                return codec.encode(Objects.requireNonNull(value, "value"), ops, target);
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
            public <T> DataResult<Pair<Pair<A, B>, T>> decode(@NotNull final DynamicOps<T> ops,
                                                              @NotNull final T input) {
                // All components read the same object; parts that may be absent would read anything else as empty
                if (!ops.isMap(input)) {
                    return DataResult.error("Expected an object, but found: " + ValueText.kindOf(ops, input));
                }
                return pair.decode(ops, input);
            }
        };
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public String describe() {
        return "(" + this.first.describe() + " × " + this.second.describe() + ")";
    }

    /**
     * {@inheritDoc}
     *
     * @return {@inheritDoc}
     */
    @NotNull
    @Override
    public List<Type<?>> children() {
        return List.of(this.first, this.second);
    }

    /**
     * One component of a product together with its value.
     *
     * @param type  the type of the component, must not be {@code null}
     * @param value the value of the component, may be {@code null}
     */
    private record Component(@NotNull Type<?> type, @Nullable Object value) {
    }
}
