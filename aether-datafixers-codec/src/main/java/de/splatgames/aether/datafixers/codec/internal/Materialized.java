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
import de.splatgames.aether.datafixers.api.internal.SharedReads;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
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
 *
 * <p>The same count decides whether a copy of SnakeYAML data, or a conversion into SnakeYAML, copies a list or map
 * that occurs in several places once for each place, as 0.5.0 did, or keeps it as one object: see
 * {@link #withinLimit(Object)}.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 */
@ApiStatus.Internal
public final class Materialized {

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
        final long[] counts = count(input, value -> children(source, value));
        final long limit = limit(counts[1]);
        if (counts[0] > limit) {
            throw Conversions.repeatsTooMuch(counts[0], limit);
        }
    }

    /**
     * Returns whether the input written out in full, each list and map at each of its places, stays within the same
     * limit that a conversion into a tree of Gson or Jackson applies. A copy within it can copy a list or map for each
     * place, as 0.5.0 did; beyond it, the copy keeps the sharing of the input.
     *
     * @param source the format of the input; must not be {@code null}
     * @param input  the input; must not be {@code null}
     * @param <U>    the type of the input
     * @return {@code true} if the input written out in full stays within the limit; {@code false} if not, or if a list
     *         or map is nested too deep or contains itself, which the copy then refuses
     */
    public static <U> boolean withinLimit(@NotNull final DynamicOps<U> source, @NotNull final U input) {
        return withinLimit(input, value -> children(source, value));
    }

    /**
     * Returns whether Java maps and lists, such as the data of SnakeYAML, written out in full stay within the limit,
     * see {@link #withinLimit(DynamicOps, Object)}. Keys of maps are not counted, as each place copies them anyway.
     *
     * @param input the maps, lists and other values; may be {@code null}
     * @return {@code true} if the input written out in full stays within the limit
     */
    public static boolean withinLimit(@Nullable final Object input) {
        return withinLimit(input, Materialized::plainChildren);
    }

    /**
     * Counts the input with the given children and compares the result with the limit.
     */
    private static boolean withinLimit(@Nullable final Object input,
                                       @NotNull final Function<Object, Iterator<?>> children) {
        if (input == null) {
            return true;
        }
        try {
            final long[] counts = count(input, children);
            return counts[0] <= limit(counts[1]);
        } catch (final IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Creates a tally that counts, before codecs read Java maps and lists such as the data of SnakeYAML, the values
     * that they would read at all places of their inputs, and tells why they must not read them if they are too many.
     * A codec reads a list or map once for each of its places and builds a value for each, as a conversion into Gson
     * or Jackson copies it for each place, so the inputs are counted as {@link #withinLimit(Object)} counts one input,
     * and the same limit applies to the sum of all inputs of the tally: the values at all places of all of them, and
     * their distinct values, a list or map that several inputs share counted once among the distinct values.
     *
     * <p>While the sum stays below {@link Conversions#MAX_REPEATED_VALUES}, which no limit is below, each input is
     * walked once without telling lists and maps apart. Beyond it, all inputs so far are counted by identity, and each
     * later input adds to that count.</p>
     *
     * @return a new, empty tally; never {@code null}
     */
    @NotNull
    public static SharedReads.Tally<Object> newTally() {
        return new Tally();
    }

    /**
     * Counts a walk of Java maps and lists that follows every place, up to a given number of values. The walk keeps
     * its open lists and maps in a stack of its own and ends at that number, or at {@link Conversions#MAX_DEPTH}
     * levels, so that a list or map that contains itself, or data that is too deep, ends it as well.
     *
     * @param input the maps, lists and other values
     * @param limit the number of values
     * @return the values at all places of the input if they are fewer than the limit and not deeper than
     *         {@link Conversions#MAX_DEPTH}, otherwise {@code -1}
     */
    private static long countBelow(@NotNull final Object input, final long limit) {
        if (limit <= 1) {
            return -1;
        }
        final Iterator<?> root = plainChildren(input);
        if (root == null) {
            return 1;
        }
        final Deque<Iterator<?>> open = new ArrayDeque<>();
        open.push(root);
        long values = 1;
        while (!open.isEmpty()) {
            final Iterator<?> children = open.peek();
            if (!children.hasNext()) {
                open.pop();
                continue;
            }
            final Object child = children.next();
            if (++values >= limit || open.size() >= Conversions.MAX_DEPTH) {
                return -1;
            }
            final Iterator<?> grandChildren = child == null ? null : plainChildren(child);
            if (grandChildren != null) {
                open.push(grandChildren);
            }
        }
        return values;
    }

    /**
     * Returns the most values allowed for an input with the given distinct values.
     */
    private static long limit(final long distinct) {
        return Math.max(Conversions.MAX_REPEATED_VALUES, Conversions.MAX_REPEAT_FACTOR * distinct);
    }

    /**
     * Counts the values of the input written out in full, and its distinct values.
     *
     * @return the values written out in full and the distinct values
     * @throws IllegalArgumentException if lists and maps are nested deeper than {@link Conversions#MAX_DEPTH}, or if
     *                                  one of them contains itself
     */
    @NotNull
    private static long[] count(@NotNull final Object input, @NotNull final Function<Object, Iterator<?>> children) {
        return count(input, children, new IdentityHashMap<>());
    }

    /**
     * Counts the values of the input written out in full, and its distinct values that the given sizes do not know
     * yet. The sizes keep the lists and maps of earlier counts, so that a list or map that several inputs share is
     * counted once among the distinct values, but at each of its places among the values.
     *
     * @param sizes the values at all places of each list and map counted so far, by identity; the count adds to it
     * @return the values written out in full and the new distinct values
     * @throws IllegalArgumentException if lists and maps are nested deeper than {@link Conversions#MAX_DEPTH}, or if
     *                                  one of them contains itself
     */
    @NotNull
    private static long[] count(@NotNull final Object input, @NotNull final Function<Object, Iterator<?>> children,
                                @NotNull final Map<Object, Long> sizes) {
        final Long counted = sizes.get(input);
        if (counted != null) {
            return new long[]{counted, 0};
        }
        final Iterator<?> root = children.apply(input);
        if (root == null) {
            return new long[]{1, 1};
        }
        final Deque<Frame> open = new ArrayDeque<>();
        sizes.put(input, OPEN);
        open.push(new Frame(input, root));
        long distinct = 1;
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
            final Object child = frame.children.next();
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
            final Iterator<?> grandChildren = children.apply(child);
            distinct++;
            if (grandChildren == null) {
                frame.add(1);
                continue;
            }
            Conversions.checkDepth(open.size());
            sizes.put(child, OPEN);
            open.push(new Frame(child, grandChildren));
        }
        return new long[]{total, distinct};
    }

    /**
     * Returns the elements of a list or the values of the entries of a map, leaving out entries with a {@code null}
     * key as the conversion does, or {@code null} for any other value.
     */
    @Nullable
    @SuppressWarnings("unchecked")
    private static <U> Iterator<?> children(@NotNull final DynamicOps<U> source, @NotNull final Object value) {
        final DataResult<Stream<U>> list = source.getList((U) value);
        if (list.isSuccess()) {
            return list.result().orElseThrow().iterator();
        }
        final DataResult<Stream<Pair<U, U>>> map = source.getMapEntries((U) value);
        if (map.isSuccess()) {
            return map.result().orElseThrow().filter(entry -> entry.first() != null).map(Pair::second).iterator();
        }
        return null;
    }

    /**
     * Returns the elements of a Java list or the values of a Java map, or {@code null} for any other value.
     */
    @Nullable
    private static Iterator<?> plainChildren(@NotNull final Object value) {
        if (value instanceof Map<?, ?> map) {
            return map.values().iterator();
        }
        if (value instanceof List<?> list) {
            return list.iterator();
        }
        return null;
    }

    /**
     * The tally of {@link #newTally()}.
     */
    private static final class Tally implements SharedReads.Tally<Object> {

        /**
         * The values at all places of the inputs so far.
         */
        private long values;

        /**
         * The inputs so far, while their values are below {@link Conversions#MAX_REPEATED_VALUES}; {@code null} once
         * the count by identity has started.
         */
        @Nullable
        private List<Object> inputs = new ArrayList<>();

        /**
         * The values at all places of each list and map of the count by identity; {@code null} before it starts.
         */
        @Nullable
        private Map<Object, Long> sizes;

        /**
         * The distinct values of the count by identity.
         */
        private long distinct;

        /**
         * The message of the first refusal, which refuses every later input too, or {@code null}.
         */
        @Nullable
        private String refusal;

        @Nullable
        @Override
        public String refuseRead(@NotNull final Object input) {
            if (this.refusal != null) {
                return this.refusal;
            }
            try {
                if (this.inputs != null) {
                    final long below = countBelow(input, Conversions.MAX_REPEATED_VALUES - this.values);
                    if (below >= 0) {
                        // Fewer values at all places than the smallest limit cannot exceed it, and a walk that tells
                        // no lists and maps apart costs little beside the read
                        this.values += below;
                        this.inputs.add(input);
                        return null;
                    }
                    final List<Object> earlier = this.inputs;
                    this.inputs = null;
                    this.sizes = new IdentityHashMap<>();
                    this.values = 0;
                    for (final Object each : earlier) {
                        add(each);
                    }
                }
                add(input);
                final long limit = limit(this.distinct);
                if (this.values > limit) {
                    this.refusal = Conversions.repeatsTooMuch(this.values, limit).getMessage();
                }
            } catch (final IllegalArgumentException e) {
                this.refusal = e.getMessage();
            }
            return this.refusal;
        }

        /**
         * Adds an input to the count by identity.
         */
        private void add(@NotNull final Object input) {
            final long[] counts = count(input, Materialized::plainChildren, Objects.requireNonNull(this.sizes));
            this.values = counts[0] > Long.MAX_VALUE - this.values ? Long.MAX_VALUE : this.values + counts[0];
            this.distinct += counts[1];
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
         * The values counted so far: the list or map itself and its children, written out in full.
         */
        long size = 1;

        Frame(@NotNull final Object value, @NotNull final Iterator<?> children) {
            this.value = value;
            this.children = children;
        }

        /**
         * Adds the size of a child, without overflowing.
         */
        void add(final long childSize) {
            this.size = childSize > Long.MAX_VALUE - this.size ? Long.MAX_VALUE : this.size + childSize;
        }
    }
}
