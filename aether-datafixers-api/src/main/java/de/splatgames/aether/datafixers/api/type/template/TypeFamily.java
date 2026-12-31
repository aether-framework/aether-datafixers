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
import de.splatgames.aether.datafixers.api.type.Type;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * A type family provides type parameters for instantiating {@link TypeTemplate} instances.
 *
 * <p>A {@code TypeFamily} acts as a context for type instantiation, mapping indices to
 * concrete {@link Type} instances. This enables parameterized and recursive type definitions where types can reference
 * other types by index, including themselves.</p>
 *
 * <h2>Purpose</h2>
 * <p>Type families serve several key purposes:</p>
 * <ul>
 *   <li>Provide type parameters for parameterized types (like generics)</li>
 *   <li>Enable recursive type definitions by allowing self-references</li>
 *   <li>Decouple type templates from their concrete instantiations</li>
 *   <li>Support polymorphic type construction</li>
 * </ul>
 *
 * <h2>Factory Methods</h2>
 * <ul>
 *   <li>{@link #of(Type[])} - Create a family from a fixed array of types</li>
 *   <li>{@link #of(java.util.function.IntFunction)} - Create a family from a function</li>
 *   <li>{@link #recursive(java.util.function.Function)} - Create a family for recursive types</li>
 *   <li>{@link #empty()} - Create an empty family (for non-parameterized types)</li>
 * </ul>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Simple Type Family</h3>
 * <pre>{@code
 * // Create a family with two type parameters
 * TypeFamily family = TypeFamily.of(Type.STRING, Type.INT);
 *
 * // Access types by index
 * Type<?> first = family.apply(0);  // Type.STRING
 * Type<?> second = family.apply(1); // Type.INT
 * }</pre>
 *
 * <h3>Recursive Type Family</h3>
 * <pre>{@code
 * // Define a recursive linked list type
 * TypeFamily listFamily = TypeFamily.recursive(self -> {
 *     // 'self' allows us to reference the type we're defining
 *     Type<?> listType = self.apply(0);
 *     return Type.optional(
 *         Type.product(
 *             Type.field("value", Type.INT),
 *             Type.field("next", listType)
 *         )
 *     );
 * });
 *
 * // Get the recursive type
 * Type<?> linkedListType = listFamily.apply(0);
 * }</pre>
 *
 * <h3>Empty Family for Simple Types</h3>
 * <pre>{@code
 * // For types with no parameters
 * TypeFamily empty = TypeFamily.empty();
 * Type<?> simpleType = template.apply(empty);
 * }</pre>
 *
 * <h2>Relationship to TypeTemplate</h2>
 * <p>A {@link TypeTemplate} uses a type family to resolve type parameters during
 * instantiation. The template calls {@link #apply(int)} to get types at specific
 * indices, which the family provides.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>TypeFamily implementations returned by the factory methods are thread-safe
 * after construction. During the definition of a recursive family, its self-reference
 * must not be handed to other threads.</p>
 *
 * @author Erik Pförtner
 * @see TypeTemplate
 * @see Type
 * @since 0.1.0
 */
public interface TypeFamily {

    /**
     * The most times that reading or writing one value may pass through the self-reference of a recursive type:
     * {@value}.
     *
     * <p>A recursive type reads and writes nested data by recursion. Each level of the data takes several frames of
     * the Java stack per combinator of the template, such as a field, an optional value, a list and an alternative.
     * Data nested deeper than this, such as a linked list of more than {@value} nodes in one another, is an error of
     * the {@link de.splatgames.aether.datafixers.api.result.DataResult}. The count is kept per thread and covers all
     * recursive types that a value passes through.</p>
     *
     * <p>On a thread with the default stack of the JVM, the limit leaves room for the common templates of the
     * library; templates that wrap each level in many more combinators can run out of stack before it. A thread
     * whose stack runs out before the limit gets an error of the result as well, and no {@link StackOverflowError}:
     * the outermost self-reference of a read or write turns it into an error.</p>
     *
     * <p>Reading also stops at the depth that the codecs of lists and fields read, 128 levels, as described for
     * {@link de.splatgames.aether.datafixers.api.codec.Codecs#list(de.splatgames.aether.datafixers.api.codec.Codec)}:
     * a template that reads one field for each level, such as a linked list, reads at most 127 self-references, as the
     * field of the innermost value counts as well, and a template that reads a list and two fields for each level
     * at most 42.</p>
     *
     * <p>The counter belongs to the thread, not to one call. A read or write that starts while another one is running
     * on the same thread, such as a codec that decodes an embedded value or runs a fixer of its own, adds its levels to
     * those of the outer one. Together they may pass through self-references at most {@value} times, and a
     * {@link StackOverflowError} in the inner one is turned into an error by the outermost self-reference of the
     * thread. Work started on another thread has a counter of its own.</p>
     *
     * @see #recursive(String, Function)
     * @since 1.0.0
     */
    int MAX_RECURSION_DEPTH = 128;

    /**
     * Creates a type family from a fixed array of types.
     *
     * <p>This is the simplest way to create a type family. The array elements
     * become the type parameters accessible by index. This is commonly used for parameterized types like generics.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Family with string key and integer value (for a Map-like type)
     * TypeFamily mapFamily = TypeFamily.of(Type.STRING, Type.INT);
     *
     * // Access types by index
     * Type<?> keyType = mapFamily.apply(0);    // Type.STRING
     * Type<?> valueType = mapFamily.apply(1);  // Type.INT
     *
     * // Use in a template
     * TypeTemplate entryTemplate = family -> Type.product(
     *     Type.field("key", family.apply(0)),
     *     Type.field("value", family.apply(1))
     * );
     * Type<?> stringIntEntry = entryTemplate.apply(mapFamily);
     * }</pre>
     *
     * @param types the types to include in the family, must not be {@code null}
     * @return a type family providing the specified types by index, never {@code null}
     * @throws NullPointerException if {@code types} or any element is {@code null}
     */
    @NotNull
    static TypeFamily of(@NotNull final Type<?>... types) {
        Preconditions.checkNotNull(types, "types must not be null");
        final List<Type<?>> typeList = List.of(types);
        return index -> {
            if (index < 0 || index >= typeList.size()) {
                throw new IndexOutOfBoundsException("Type family index " + index + " out of bounds (size: " + typeList.size() + ")");
            }
            return typeList.get(index);
        };
    }

    /**
     * Creates a type family from a function that computes types on demand.
     *
     * <p>This factory allows dynamic type computation based on the requested
     * index. It's useful for infinite or computed type families where the types are determined at access time.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Family that returns string type at index 0, int for all others
     * TypeFamily dynamic = TypeFamily.of(index ->
     *     index == 0 ? Type.STRING : Type.INT
     * );
     *
     * Type<?> first = dynamic.apply(0);   // Type.STRING
     * Type<?> other = dynamic.apply(5);   // Type.INT
     * }</pre>
     *
     * @param function the function mapping indices to types, must not be {@code null}
     * @return a type family that delegates to the function, never {@code null}
     * @throws NullPointerException if {@code function} is {@code null}
     */
    @NotNull
    static TypeFamily of(@NotNull final IntFunction<Type<?>> function) {
        Preconditions.checkNotNull(function, "function must not be null");
        return function::apply;
    }

    /**
     * Creates a type family for recursive types that reference themselves.
     *
     * <p>The provided function receives a type family that can be used to reference
     * the type being defined at index 0, enabling recursive definitions like linked lists, trees, or nested
     * structures.</p>
     *
     * <p>During the definition, index 0 returns a lazy self-reference. It can be placed inside other types, but it cannot
     * read or write values and has no children until the definition has returned. Its description is {@code µ0}, so that
     * the description of a recursive type ends.</p>
     *
     * <p>Every self-reference has to stand below a field, a list, or another type that takes a part of the data. A
     * definition that refers to itself for the same data, such as {@code self -> self.apply(0)}, never ends when it is
     * used.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Define a linked list type: Optional<{value: Int, next: Self}>
     * TypeFamily listFamily = TypeFamily.recursive(self -> {
     *     Type<?> listNode = Type.product(
     *         Type.field("value", Type.INT),
     *         Type.field("next", self.apply(0))  // Self-reference
     *     );
     *     return Type.optional(listNode);
     * });
     * // JSON: {"value": 1, "next": {"value": 2, "next": null}}
     *
     * // Get the recursive type
     * Type<?> linkedListType = listFamily.apply(0);
     *
     * // Define a binary tree type
     * TypeFamily treeFamily = TypeFamily.recursive(self -> Type.product(
     *     Type.field("value", Type.STRING),
     *     Type.product(
     *         Type.optionalField("left", self.apply(0)),
     *         Type.optionalField("right", self.apply(0))
     *     )
     * ));
     * // JSON: {"value": "a", "left": {"value": "b"}, "right": {"value": "c"}}
     * }</pre>
     *
     * @param definition the function defining the recursive type; receives a family that provides self-reference at
     *                   index 0, must not be {@code null}
     * @return a type family where index 0 is the recursive type, never {@code null}
     * @throws NullPointerException  if {@code definition} is {@code null} or returns {@code null}
     * @throws IllegalStateException if the definition reads or writes a value with the self-reference
     * @see #recursive(String, Function)
     */
    @NotNull
    static TypeFamily recursive(@NotNull final Function<TypeFamily, Type<?>> definition) {
        return recursive("µ0", definition);
    }

    /**
     * Creates a type family for recursive types whose self-reference has a name.
     *
     * <p>This works like {@link #recursive(Function)}. The name appears in {@link Type#describe()} wherever the type
     * refers to itself.</p>
     *
     * <p>Reading or writing a value passes through the self-reference at most {@link #MAX_RECURSION_DEPTH} times;
     * deeper data is an error of the result.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TypeFamily node = TypeFamily.recursive("node", self -> Type.product(
     *     Type.field("value", Type.STRING),
     *     Type.optionalField("next", self.apply(0))
     * ));
     * node.apply(0).describe();  // "(value: string × ?next: node)"
     * }</pre>
     *
     * @param name       the name of the self-reference, must not be {@code null}
     * @param definition the function defining the recursive type; receives a family that provides self-reference at
     *                   index 0, must not be {@code null}
     * @return a type family where index 0 is the recursive type, never {@code null}
     * @throws NullPointerException  if {@code name} or {@code definition} is {@code null}, or if {@code definition}
     *                               returns {@code null}
     * @throws IllegalStateException if the definition reads or writes a value with the self-reference
     * @see #recursive(Function)
     * @since 1.0.0
     */
    @NotNull
    static TypeFamily recursive(@NotNull final String name,
                                @NotNull final Function<TypeFamily, Type<?>> definition) {
        Preconditions.checkNotNull(name, "name must not be null");
        Preconditions.checkNotNull(definition, "definition must not be null");
        // The self-reference breaks the recursive dependency: it looks up its target when it is used
        final SelfReferenceType<?> reference = new SelfReferenceType<>(name);
        final Type<?> target = Preconditions.checkNotNull(
                definition.apply(index -> atIndexZero(index, reference)), "definition must not return null");
        reference.define(target);
        return index -> atIndexZero(index, target);
    }

    /**
     * Returns the only type of a recursive family.
     *
     * @param index the requested index
     * @param type  the type at index 0, must not be {@code null}
     * @return {@code type}, never {@code null}
     * @throws IndexOutOfBoundsException if {@code index} is not 0
     */
    @NotNull
    private static Type<?> atIndexZero(final int index,
                                       @NotNull final Type<?> type) {
        if (index != 0) {
            throw new IndexOutOfBoundsException("Recursive type family only supports index 0");
        }
        return type;
    }

    /**
     * Creates an empty type family that has no type parameters.
     *
     * <p>The empty family is used for non-parameterized types that don't require
     * any type arguments. Any attempt to access a type by index will throw an exception.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Simple type template that doesn't use parameters
     * TypeTemplate stringType = family -> Type.STRING;
     *
     * // Use empty family since no parameters are needed
     * Type<?> type = stringType.apply(TypeFamily.empty());
     *
     * // Accessing any index throws
     * TypeFamily.empty().apply(0);  // throws IndexOutOfBoundsException
     * }</pre>
     *
     * @return an empty type family with no types, never {@code null}
     */
    @NotNull
    static TypeFamily empty() {
        return index -> {
            throw new IndexOutOfBoundsException("Empty type family has no types");
        };
    }

    /**
     * Gets the type at the given index in this family.
     *
     * <p>Type families provide type parameters by index. The valid indices depend
     * on how the family was created: array-based families have indices from 0 to length-1, function-based families may
     * support any indices, and recursive families typically only support index 0.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * // Array-based family with two types
     * TypeFamily pair = TypeFamily.of(Type.STRING, Type.INT);
     * Type<?> first = pair.apply(0);   // Type.STRING
     * Type<?> second = pair.apply(1);  // Type.INT
     * pair.apply(2);  // throws IndexOutOfBoundsException
     *
     * // Recursive family for self-reference
     * TypeFamily recursive = TypeFamily.recursive(self -> {
     *     Type<?> listElement = self.apply(0);  // References the type being defined
     *     return Type.product(
     *         Type.field("value", Type.INT),
     *         Type.optionalField("next", listElement)
     *     );
     * });
     * }</pre>
     *
     * @param index the zero-based index of the type parameter to retrieve
     * @return the type at the specified index, never {@code null}
     * @throws IndexOutOfBoundsException if the index is outside the valid range for this family
     */
    @NotNull
    Type<?> apply(final int index);
}
