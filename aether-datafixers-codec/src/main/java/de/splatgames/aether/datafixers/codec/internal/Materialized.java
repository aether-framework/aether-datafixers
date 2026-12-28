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

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Counts the values that a tree of Gson or Jackson would hold after a conversion from an input that may share lists
 * and maps, before the conversion builds anything.
 *
 * <p>Such a conversion copies a list or map for each of its places, so the tree holds the input as written out in
 * full. This count walks each distinct list or map of the input once, remembers its written-out size by identity,
 * and adds that size again at each further place. The tree may hold at most
 * {@link Conversions#MAX_REPEATED_VALUES} values, or {@link Conversions#MAX_REPEAT_FACTOR} times the distinct values
 * of the input if that is more. A list or map counts as one value, empty or not, and so does each value in it that is
 * no list or map; keys of maps are not counted. The walk keeps its open lists and maps in a stack of its own and
 * applies {@link Conversions#MAX_DEPTH}, so its time and memory grow with the distinct values of the input.</p>
 */
@ApiStatus.Internal
final class Materialized {

    /**
     * The size of a list or map that is still open in the walk; reaching it again means it contains itself.
     */
    private static final long OPEN = -1;

    private Materialized() {
        // static methods only
    }

    /**
     * Counts the values that a tree would hold after the conversion of the input, and refuses it if they are too many.
     *
     * @param source the format of the input
     * @param input  the input
     * @param <U>    the type of the input
     * @throws IllegalArgumentException if the tree would hold too many values, if lists and maps are nested deeper
     *                                  than {@link Conversions#MAX_DEPTH}, or if one of them contains itself
     */
    static <U> void check(@NotNull final DynamicOps<U> source, @NotNull final U input) {
        final Map<Object, Long> sizes = new IdentityHashMap<>();
        final Deque<Frame> open = new ArrayDeque<>();
        long distinct = 0;
        final Iterator<?> root = children(source, input);
        if (root == null) {
            return;
        }
        sizes.put(input, OPEN);
        open.push(new Frame(input, root));
        distinct++;
        long total = 0;
        while (!open.isEmpty()) {
            final Frame frame = open.peek();
            if (!frame.children.hasNext()) {
                open.pop();
                sizes.put(frame.value, frame.size);
                final Frame parent = open.peek();
                if (parent == null) {
                    total = frame.size;
                } else {
                    parent.add(frame.size);
                }
                continue;
            }
            final Object next = frame.children.next();
            final Object child;
            if (next instanceof Pair<?, ?> entry && frame.map) {
                if (entry.first() == null) {
                    continue; // left out by the conversion
                }
                child = entry.second();
            } else {
                child = next;
            }
            if (child == null) {
                frame.add(1);
                distinct++;
                continue;
            }
            final Long known = sizes.get(child);
            if (known != null) {
                if (known == OPEN) {
                    throw Conversions.containsItself();
                }
                frame.add(known);
                continue;
            }
            @SuppressWarnings("unchecked")
            final Iterator<?> grandChildren = children(source, (U) child);
            distinct++;
            if (grandChildren == null) {
                frame.add(1);
                continue;
            }
            Conversions.checkDepth(open.size());
            sizes.put(child, OPEN);
            open.push(new Frame(child, grandChildren));
        }
        final long limit = Math.max(Conversions.MAX_REPEATED_VALUES, Conversions.MAX_REPEAT_FACTOR * distinct);
        if (total > limit) {
            throw Conversions.repeatsTooMuch(total, limit);
        }
    }

    /**
     * Returns the elements of a list or the entries of a map, or {@code null} for any other value.
     */
    @Nullable
    private static <U> Iterator<?> children(@NotNull final DynamicOps<U> source, @NotNull final U value) {
        final DataResult<Stream<U>> list = source.getList(value);
        if (list.isSuccess()) {
            return new Marked(list.result().orElseThrow().iterator(), false);
        }
        final DataResult<Stream<Pair<U, U>>> map = source.getMapEntries(value);
        if (map.isSuccess()) {
            return new Marked(map.result().orElseThrow().iterator(), true);
        }
        return null;
    }

    /**
     * An iterator over the children of a list or map that knows which of the two it is.
     */
    private record Marked(@NotNull Iterator<?> children, boolean map) implements Iterator<Object> {

        @Override
        public boolean hasNext() {
            return this.children.hasNext();
        }

        @Override
        public Object next() {
            return this.children.next();
        }
    }

    /**
     * A list or map that the walk has opened, with the size counted so far.
     */
    private static final class Frame {

        /**
         * The list or map.
         */
        final Object value;

        /**
         * Its elements or entries that are left.
         */
        final Iterator<?> children;

        /**
         * Whether the children are entries of a map.
         */
        final boolean map;

        /**
         * The values counted so far: the list or map itself and its children, written out in full.
         */
        long size = 1;

        Frame(@NotNull final Object value, @NotNull final Iterator<?> children) {
            this.value = value;
            this.children = children;
            this.map = children instanceof Marked marked && marked.map();
        }

        /**
         * Adds the size of a child, without overflowing.
         */
        void add(final long childSize) {
            this.size = childSize > Long.MAX_VALUE - this.size ? Long.MAX_VALUE : this.size + childSize;
        }
    }
}
