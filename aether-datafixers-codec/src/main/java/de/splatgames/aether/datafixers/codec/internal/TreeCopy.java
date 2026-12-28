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
package de.splatgames.aether.datafixers.codec.internal;

import com.google.common.base.Preconditions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * Copies a tree of objects and arrays within one format, without recursion.
 *
 * <p>The copy keeps its own list of the open objects and arrays instead of the Java stack, so that it needs the same
 * small amount of stack for every depth. It follows at most {@link Conversions#MAX_DEPTH} levels, refuses an object
 * or array that contains itself, and counts the values below objects and arrays that occur more than once with
 * {@link Repeats}, which needs identity sets only for large trees. Leaves are kept or copied by the shape; texts are
 * not counted, as the libraries of this class share them without cost. Each adapter describes its tree with a
 * {@link Shape}.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are stateless and can be called from any thread, as long as the tree is not changed meanwhile.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class TreeCopy {

    /**
     * Private constructor, this class has only static methods.
     */
    private TreeCopy() {
        // Static methods only
    }

    /**
     * The objects and arrays of a tree library, as {@link #copy(Shape, Object, int)} needs them.
     *
     * @param <N> the type of a node of the tree
     */
    public interface Shape<N> {

        /**
         * Tells whether a node is an object with named fields.
         *
         * @param node the node
         * @return {@code true} for an object
         */
        boolean isObject(@NotNull N node);

        /**
         * Tells whether a node is an array.
         *
         * @param node the node
         * @return {@code true} for an array
         */
        boolean isArray(@NotNull N node);

        /**
         * Returns the fields of an object in their order.
         *
         * @param object an object
         * @return the fields; never {@code null}
         */
        @NotNull
        Iterator<Map.Entry<String, N>> fields(@NotNull N object);

        /**
         * Returns the elements of an array in their order.
         *
         * @param array an array
         * @return the elements; never {@code null}
         */
        @NotNull
        Iterator<N> elements(@NotNull N array);

        /**
         * Creates an empty object.
         *
         * @return the new object; never {@code null}
         */
        @NotNull
        N newObject();

        /**
         * Creates an empty array.
         *
         * @return the new array; never {@code null}
         */
        @NotNull
        N newArray();

        /**
         * Sets a field of a new object.
         *
         * @param object the new object
         * @param key    the name of the field
         * @param value  the copied value
         * @throws IllegalArgumentException if the format has no place for the value
         */
        void put(@NotNull N object, @NotNull String key, @NotNull N value);

        /**
         * Adds an element to a new array.
         *
         * @param array the new array
         * @param value the copied value
         * @throws IllegalArgumentException if the format has no place for the value
         */
        void add(@NotNull N array, @NotNull N value);

        /**
         * Copies a node that is neither an object nor an array.
         *
         * @param node the node
         * @return the copy, or the node itself if it cannot be changed; never {@code null}
         */
        @NotNull
        N leaf(@NotNull N node);

        /**
         * Returns the Java value inside a node that is no object or array, such as its text, number or bytes, as
         * {@link Repeats#textLength(Object)} measures it.
         *
         * @param node the node
         * @return the value inside it, or {@code null} for a boolean, a null or a node of an unknown kind
         */
        @Nullable
        Object scalar(@NotNull N node);
    }

    /**
     * Copies a tree that lies below a known number of objects and arrays.
     *
     * @param shape the description of the tree library; must not be {@code null}
     * @param value the tree; must not be {@code null}
     * @param depth the number of objects and arrays around the tree, such as 1 for a value that becomes an element or a
     *              field
     * @param <N>   the type of a node
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if objects and arrays are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, if the ones that occur more than once would make
     *                                  more than {@link Conversions#MAX_REPEATED_VALUES} values again, or if the
     *                                  shape refuses a value
     */
    @NotNull
    public static <N> N copy(@NotNull final Shape<N> shape, @NotNull final N value, final int depth) {
        Preconditions.checkNotNull(shape, "shape must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!isContainer(shape, value)) {
            return shape.leaf(value);
        }
        return Repeats.run(repeats -> walk(shape, value, depth, repeats));
    }

    /**
     * Copies an object or array in one walk with the given limits.
     */
    @NotNull
    private static <N> N walk(@NotNull final Shape<N> shape,
                              @NotNull final N value,
                              final int depth,
                              @NotNull final Repeats repeats) {
        final Deque<Level<N>> open = new ArrayDeque<>();
        final N root = enter(shape, value, depth, repeats, open);
        while (!open.isEmpty()) {
            final Level<N> level = open.peek();
            if (!level.children.hasNext()) {
                open.pop();
                repeats.leave(level.source, level.repeated);
                continue;
            }
            repeats.count();
            final Object next = level.children.next();
            final String key;
            final N child;
            if (level.object) {
                @SuppressWarnings("unchecked")
                final Map.Entry<String, N> entry = (Map.Entry<String, N>) next;
                key = entry.getKey();
                child = entry.getValue();
            } else {
                key = null;
                @SuppressWarnings("unchecked")
                final N element = (N) next;
                child = element;
            }
            if (key != null && key.length() >= Conversions.MIN_COUNTED_TEXT && repeats.earlierKey(key) == null) {
                repeats.rememberKey(key, key);
            }
            final N copy = isContainer(shape, child)
                    ? enter(shape, child, depth + open.size(), repeats, open)
                    : leaf(shape, child, repeats);
            attach(shape, level, key, copy);
        }
        return root;
    }

    /**
     * Tells whether a node is an object or an array.
     */
    /**
     * Copies a node that is no object or array, once for all its places if its text is long.
     *
     * <p>A node whose value has a text of at least {@link Conversions#MIN_COUNTED_TEXT} characters is remembered, and
     * every later place counts against {@link Conversions#MAX_REPEATED_TEXT}, because a writer repeats the text at
     * every place.</p>
     */
    @NotNull
    private static <N> N leaf(@NotNull final Shape<N> shape, @NotNull final N node, @NotNull final Repeats repeats) {
        final Object scalar = shape.scalar(node);
        final int length = Repeats.textLength(scalar);
        if (scalar == null || length < Conversions.MIN_COUNTED_TEXT) {
            return shape.leaf(node);
        }
        @SuppressWarnings("unchecked")
        N earlier = (N) repeats.earlier(node);
        if (earlier == null) {
            @SuppressWarnings("unchecked")
            final N inner = (N) repeats.earlier(scalar);
            earlier = inner;
        }
        if (earlier != null) {
            return earlier;
        }
        final N copy = shape.leaf(node);
        repeats.remember(node, scalar, copy, length);
        return copy;
    }

    private static <N> boolean isContainer(@NotNull final Shape<N> shape, @NotNull final N node) {
        return shape.isObject(node) || shape.isArray(node);
    }

    /**
     * Opens an object or array: checks the limits, creates its copy and puts it on top of the open levels.
     *
     * @return the new, still empty copy
     */
    @NotNull
    private static <N> N enter(@NotNull final Shape<N> shape,
                               @NotNull final N source,
                               final int depth,
                               @NotNull final Repeats repeats,
                               @NotNull final Deque<Level<N>> open) {
        repeats.checkDepth(depth);
        final boolean object = shape.isObject(source);
        final boolean repeated = repeats.enter(source);
        final N target = object ? shape.newObject() : shape.newArray();
        final Iterator<?> children = object ? shape.fields(source) : shape.elements(source);
        open.push(new Level<>(source, target, children, object, repeated));
        return target;
    }

    /**
     * Puts a copied child into the copy of its parent.
     */
    private static <N> void attach(@NotNull final Shape<N> shape,
                                   @NotNull final Level<N> parent,
                                   @Nullable final String key,
                                   @NotNull final N child) {
        if (parent.object) {
            shape.put(parent.target, Preconditions.checkNotNull(key), child);
        } else {
            shape.add(parent.target, child);
        }
    }

    /**
     * An object or array whose children are being copied.
     *
     * @param source   the original
     * @param target   its copy
     * @param children the children that are left
     * @param object   whether it is an object
     * @param repeated whether it was reached before, see {@link Repeats#enter(Object)}
     * @param <N>      the type of a node
     */
    private record Level<N>(@NotNull N source, @NotNull N target, @NotNull Iterator<?> children, boolean object,
                            boolean repeated) {
    }
}
