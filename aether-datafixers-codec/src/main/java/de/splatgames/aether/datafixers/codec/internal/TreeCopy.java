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
 * Copies a tree of objects and arrays within one format, with a bounded depth of recursion.
 *
 * <p>The first {@value #RECURSION_LEVELS} levels are copied with recursion, which is as fast as the copy methods of
 * the libraries. Below them the copy keeps its own list of the open objects and arrays instead of the Java stack, so
 * that it needs the same small amount of stack for every depth. It follows at most {@link Conversions#MAX_DEPTH} levels and refuses an
 * object or array that contains itself, with {@link Repeats#runTree(java.util.function.Function)}. An object or array
 * that occurs in several places is copied once per place without a limit: the parsers of Gson and Jackson never share
 * a node, so a shared node comes from the code of a program, such as a fix that writes one default object into every
 * entry. Leaves are kept or copied by the shape. Each adapter describes its tree with a {@link Shape}.</p>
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
     * The number of levels below the start of a copy that it copies with recursion: {@value}. Deeper levels are
     * copied without recursion, so a copy needs the stack of this many levels at most.
     */
    public static final int RECURSION_LEVELS = 64;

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
         * Creates an empty array with room for the elements of another array.
         *
         * @param source the array whose elements the new array will get
         * @return the new array; never {@code null}
         */
        @NotNull
        N newArray(@NotNull N source);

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
     *                                  one of them contains itself, or if the shape refuses a value
     */
    @NotNull
    public static <N> N copy(@NotNull final Shape<N> shape, @NotNull final N value, final int depth) {
        Preconditions.checkNotNull(shape, "shape must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!isContainer(shape, value)) {
            return shape.leaf(value);
        }
        return copyNear(shape, value, depth, new Object[RECURSION_LEVELS], 0);
    }

    /**
     * Copies an object or array with recursion, as long as it lies fewer than {@link #RECURSION_LEVELS} levels below
     * the start of the copy, and hands the deeper levels over to {@link #walk(Shape, Object, int, Repeats)}.
     *
     * <p>Most trees are shallow, and recursion copies them as fast as the copy methods of the libraries. The few
     * levels of recursion need little stack, whatever the depth of the tree. The objects and arrays on the way down are
     * kept in {@code path}, so that the walk can still tell an object or array that contains itself from a deep
     * tree.</p>
     *
     * @param shape the description of the tree library
     * @param value an object or array
     * @param depth the number of objects and arrays around the value
     * @param path  the objects and arrays around the value since the start of the copy
     * @param level the number of entries of {@code path} in use
     * @param <N>   the type of a node
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if objects and arrays are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, or if the shape refuses a value
     */
    @NotNull
    private static <N> N copyNear(@NotNull final Shape<N> shape,
                                  @NotNull final N value,
                                  final int depth,
                                  @NotNull final Object[] path,
                                  final int level) {
        if (level == RECURSION_LEVELS || depth >= Conversions.MAX_DEPTH) {
            return walkBelow(shape, value, depth, path, level);
        }
        path[level] = value;
        if (shape.isObject(value)) {
            final N target = shape.newObject();
            final Iterator<Map.Entry<String, N>> fields = shape.fields(value);
            while (fields.hasNext()) {
                final Map.Entry<String, N> field = fields.next();
                final N child = field.getValue();
                shape.put(target, field.getKey(), isContainer(shape, child)
                        ? copyNear(shape, child, depth + 1, path, level + 1)
                        : shape.leaf(child));
            }
            return target;
        }
        final N target = shape.newArray(value);
        final Iterator<N> elements = shape.elements(value);
        while (elements.hasNext()) {
            final N child = elements.next();
            shape.add(target, isContainer(shape, child)
                    ? copyNear(shape, child, depth + 1, path, level + 1)
                    : shape.leaf(child));
        }
        return target;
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
            final N copy = isContainer(shape, child)
                    ? enter(shape, child, depth + open.size(), repeats, open)
                    : shape.leaf(child);
            attach(shape, level, key, copy);
        }
        return root;
    }

    /**
     * Copies an object or array below the levels of recursion without recursion.
     *
     * @param shape the description of the tree library; must not be {@code null}
     * @param value an object or array; must not be {@code null}
     * @param depth the number of objects and arrays around the value
     * @param path  the objects and arrays around the value since the start of the copy, so that one that contains
     *              itself is told apart from a deep tree; must not be {@code null}
     * @param level the number of entries of {@code path} in use
     * @param <N>   the type of a node
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if objects and arrays are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, or if the shape refuses a value
     */
    @NotNull
    public static <N> N walkBelow(@NotNull final Shape<N> shape,
                                  @NotNull final N value,
                                  final int depth,
                                  @NotNull final Object[] path,
                                  final int level) {
        return Repeats.runTree(repeats -> {
            for (int i = 0; i < level; i++) {
                repeats.enter(path[i]);
            }
            return walk(shape, value, depth, repeats);
        });
    }

    /**
     * Tells whether a node is an object or an array.
     */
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
        final N target = object ? shape.newObject() : shape.newArray(source);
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
