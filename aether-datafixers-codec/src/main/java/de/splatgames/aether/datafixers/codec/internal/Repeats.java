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

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * The state of one copy or conversion: the lists and maps on the current path, for the depth limit, and the results
 * of the values that the walk reached before.
 *
 * <p>A walk of {@link #run(Function)}, as the copies of {@code SnakeYamlOps} and the conversions from SnakeYAML make
 * them, remembers the result of each list or map of its input by identity, never by {@code equals} or
 * {@code hashCode}. A list or map that occurs in several places, such as a YAML alias or one default map that a fix
 * put into many entries, is walked once, and the walk finds its result again in each further place. A copy of
 * SnakeYAML puts the same result in every place, as the list or map was in the input, so that time and memory grow
 * with the number of distinct lists and maps, however often they occur. A conversion into a tree of Gson or Jackson
 * copies the result for each further place, because these trees are changed in place by the programs that use them;
 * it counts the values made again with {@link #countAgain(long)}, so that a few lists and maps that refer to each
 * other many times cannot make a tree that is far larger than the input. A list or map that the walk reaches again
 * before it has finished it contains itself and is refused. A result that is found again keeps the depth limit: the
 * walk knows how many levels of lists and maps it has, and refuses it in a place where it would reach deeper than
 * {@link Conversions#MAX_DEPTH}.</p>
 *
 * <p>A value that is no list or map, such as the Base64 text of binary data, is remembered by identity in the same
 * way when its text is long, so that it is converted once for all its places. Text that the walk makes anew at each
 * place counts, with {@link #countText(long)}, up to {@link Conversions#MAX_KEY_TEXT}: the text of a map key that is
 * a list, map or set, or of a key of an unknown class.</p>
 *
 * <p>{@link TreeCopy} uses only the path and the depth limit: it copies trees of Gson and Jackson, whose parsers
 * never share a node.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An instance is used for one walk on one thread.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class Repeats {

    /**
     * The number of entries that the path has room for at first.
     */
    private static final int INITIAL_PATH = 16;

    /**
     * The length that a date counts with, the length of its longest text.
     */
    static final int DATE_LENGTH = 24;

    /**
     * The length that a {@code long}, {@code int}, {@code double} or other number of fixed size counts with, the
     * length of its longest text.
     */
    static final int NUMBER_LENGTH = 24;

    /**
     * The characters that a decimal may need besides its digits: sign, point and exponent.
     */
    private static final int DECIMAL_EXTRA = 16;

    /**
     * The decimal logarithm of 2, the decimal digits per bit.
     */
    private static final double LOG10_2 = 0.30103;

    /**
     * The walk that runs on this thread, so that the operations of a format that the walk calls can count what they
     * make, such as the text of a key that is no string.
     */
    private static final ThreadLocal<Repeats> CURRENT = new ThreadLocal<>();

    /**
     * Whether this walk remembers the results of lists and maps, see {@link #run(Function)}.
     */
    private final boolean remembering;

    /**
     * The lists and maps of the current path, from the outermost one down.
     */
    @NotNull
    private Object[] path = new Object[INITIAL_PATH];

    /**
     * The number of entries of {@link #path} in use.
     */
    private int depth;

    /**
     * The results of the values reached before, by identity: the result itself for a value that is no list or map,
     * a {@link Made} for a list or map.
     */
    @Nullable
    private Map<Object, Object> results;

    /**
     * The texts of keys reached before, by identity.
     */
    @Nullable
    private Map<Object, String> keys;

    /**
     * The values that the walk met for the first time, see {@link #count()}.
     */
    private long values;

    /**
     * The values that the walk made again, see {@link #countAgain(long)}.
     */
    private long again;

    /**
     * The characters of the texts that the walk made anew.
     */
    private long text;

    /**
     * Creates the state of one walk.
     *
     * @param remembering whether the walk remembers the results of lists and maps
     */
    private Repeats(final boolean remembering) {
        this.remembering = remembering;
    }

    /**
     * Runs a walk that copies each list or map of its input once, as the walk that runs on this thread. The walk
     * remembers the result of every list or map by identity, so that it finds it again in each further place of the
     * list or map, and refuses one that contains itself as soon as it reaches it inside itself.
     *
     * @param walk the walk; must not be {@code null}
     * @param <R>  the type of the result
     * @return the result of the walk
     * @throws IllegalArgumentException if the walk reaches a limit
     */
    @NotNull
    public static <R> R run(@NotNull final Function<Repeats, R> walk) {
        return run(true, walk);
    }

    /**
     * Runs a walk of a tree of Gson or Jackson, which checks only the depth, as the walk that runs on this thread.
     * It remembers nothing: the parsers of these libraries never put one node in several places, and a node that
     * contains itself is nested without end and fails the depth check, which names it.
     *
     * @param walk the walk; must not be {@code null}
     * @param <R>  the type of the result
     * @return the result of the walk
     * @throws IllegalArgumentException if the walk goes deeper than {@link Conversions#MAX_DEPTH}
     */
    @NotNull
    public static <R> R runTree(@NotNull final Function<Repeats, R> walk) {
        return run(false, walk);
    }

    /**
     * Runs a walk that copies a list or map at each of its places, as the walk that runs on this thread. It remembers
     * no list or map: a caller uses it only after {@link Conversions#repeatsWithinLimits(Object)} has counted that the
     * copies stay within the limits and that no list or map contains itself. Long values that are no list or map are
     * still remembered, as in {@link #run(Function)}.
     *
     * @param walk the walk; must not be {@code null}
     * @param <R>  the type of the result
     * @return the result of the walk
     * @throws IllegalArgumentException if the walk reaches a limit
     */
    @NotNull
    public static <R> R runEachPlace(@NotNull final Function<Repeats, R> walk) {
        return run(false, walk);
    }

    /**
     * Runs a walk as the walk that runs on this thread.
     */
    @NotNull
    private static <R> R run(final boolean remembering, @NotNull final Function<Repeats, R> walk) {
        Preconditions.checkNotNull(walk, "walk must not be null");
        final Repeats outer = CURRENT.get();
        try {
            final Repeats repeats = new Repeats(remembering);
            CURRENT.set(repeats);
            return walk.apply(repeats);
        } finally {
            if (outer == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(outer);
            }
        }
    }

    /**
     * Returns the walk that runs on this thread, for the operations of a format that the walk calls.
     *
     * @return the innermost walk on this thread, or {@code null} outside of one
     */
    @Nullable
    public static Repeats current() {
        return CURRENT.get();
    }

    /**
     * Checks the depth of a list or map that the walk is about to enter.
     *
     * @param depth the number of lists and maps around it
     * @throws IllegalArgumentException if it lies {@link Conversions#MAX_DEPTH} levels deep or deeper, with a message
     *                                  that names a list or map that contains itself if the path holds one twice
     */
    public void checkDepth(final int depth) {
        if (depth < Conversions.MAX_DEPTH) {
            return;
        }
        final Set<Object> onPath = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int k = 0; k < this.depth; k++) {
            if (!onPath.add(this.path[k])) {
                throw Conversions.containsItself();
            }
        }
        throw Conversions.tooDeep();
    }

    /**
     * Notes that the walk enters a list or map that it did not finish before, see {@link #earlier(Object, int)}.
     *
     * @param collection the list or map
     * @return the record of its result, which {@link #finish} fills in, or {@code null} in a walk of
     *         {@link #runTree(Function)}
     */
    @Nullable
    public Made enter(@NotNull final Object collection) {
        if (this.depth == this.path.length) {
            this.path = Arrays.copyOf(this.path, this.depth * 2);
        }
        this.path[this.depth++] = collection;
        if (!this.remembering) {
            return null;
        }
        final Made made = new Made();
        results().put(collection, made);
        return made;
    }

    /**
     * Notes that the walk leaves the innermost list or map it entered.
     */
    public void leave() {
        this.path[--this.depth] = null;
    }

    /**
     * Records the finished result of a list or map, so that its further places find it.
     *
     * @param made   the record that {@link #enter(Object)} returned, or {@code null}
     * @param result the result
     * @param levels the levels of lists and maps of the result, 1 for one without lists and maps inside
     * @param values the values below the result, each list, map and other value counted once per place
     */
    public void finish(@Nullable final Made made,
                       @NotNull final Object result,
                       final int levels,
                       final long values) {
        if (made != null) {
            made.result = result;
            made.levels = levels;
            made.values = values;
        }
    }

    /**
     * Returns the result of a value that was reached before: the result itself for a value that is no list or map,
     * or the {@link Made} record of a list or map.
     *
     * @param value the value of the input
     * @param depth the number of lists and maps around the place where the result would go
     * @return its earlier result, or {@code null} if it was not reached before
     * @throws IllegalArgumentException if the value is a list or map whose walk is not finished, because it contains
     *                                  itself, or whose result would reach deeper than {@link Conversions#MAX_DEPTH}
     *                                  levels in this place
     */
    @Nullable
    public Object earlier(@NotNull final Object value, final int depth) {
        final Object result = this.results != null ? this.results.get(value) : null;
        if (result instanceof Made made) {
            if (made.result == null) {
                throw Conversions.containsItself();
            }
            if (depth + made.levels > Conversions.MAX_DEPTH) {
                throw Conversions.tooDeep();
            }
        }
        return result;
    }

    /**
     * Records the result of a value that is no list or map, so that its other places share it.
     *
     * @param leaf   the value of the input
     * @param result its result
     */
    public void remember(@NotNull final Object leaf, @NotNull final Object result) {
        results().put(leaf, result);
    }

    /**
     * Records the result of a value under the value and under a second object that stands for the same value, such
     * as the text inside a node, so that the walk finds it again by either one.
     *
     * @param leaf   the value
     * @param inner  the object inside the value, or the value itself
     * @param result the result of the value
     */
    public void remember(@NotNull final Object leaf, @NotNull final Object inner, @NotNull final Object result) {
        final Map<Object, Object> table = results();
        table.put(leaf, result);
        table.put(inner, result);
    }

    /**
     * Returns the table of results, and creates it the first time.
     */
    @NotNull
    private Map<Object, Object> results() {
        if (this.results == null) {
            this.results = new IdentityHashMap<>();
        }
        return this.results;
    }

    /**
     * Counts a value that the walk meets for the first time: an element of a list or an entry of a map.
     */
    public void count() {
        this.values++;
    }

    /**
     * Counts the values of a result that the walk makes once more for a further place of a list or map, as a
     * conversion into a tree of Gson or Jackson does, whose copies are not shared.
     *
     * @param count the values below the result, as {@link Made#values()} gives them
     * @throws IllegalArgumentException if the values made again are more than
     *                                  {@link Conversions#MAX_REPEATED_VALUES} and more than
     *                                  {@link Conversions#MAX_REPEAT_FACTOR} times the values met for the first time
     */
    public void countAgain(final long count) {
        this.again += count;
        if (!Conversions.repeatsAllowed(this.again, this.values)) {
            throw Conversions.repeatsTooMuch(this.values);
        }
    }

    /**
     * Returns the text of a key that was reached before, such as a long number. Keys have a table of their own, as
     * the text of a key differs from the copy of the same value.
     *
     * @param key the key of the input
     * @return its earlier text, or {@code null} if it was not reached before
     */
    @Nullable
    public String earlierKey(@NotNull final Object key) {
        return this.keys != null ? this.keys.get(key) : null;
    }

    /**
     * Records the text of a key that is reached for the first time, so that its other places share it.
     *
     * @param key  the key of the input
     * @param text its text
     */
    public void rememberKey(@NotNull final Object key, @NotNull final String text) {
        if (this.keys == null) {
            this.keys = new IdentityHashMap<>();
        }
        this.keys.put(key, text);
    }
    /**
     * Returns the number of characters that the text of a value that is no list or map has, or a close upper
     * estimate of it, without making the text.
     *
     * <p>A text counts with its length, a binary value with the length of its Base64 text, a date with the length of
     * its longest text, and a whole number or decimal with its digits, its sign and room for an exponent. The other
     * numbers of Java, such as {@link Long} and {@link Double}, count with the length of their longest text. A boolean
     * counts as 0. A value of another class, such as an object of a custom constructor of SnakeYAML, has no known
     * text: the result is -1, and the caller decides.</p>
     *
     * @param value the value; may be {@code null}
     * @return the length of its text, 0 for {@code null} and booleans, or -1 for a value of an unknown class
     */
    public static int textLength(@Nullable final Object value) {
        if (value == null || value instanceof Boolean) {
            return 0;
        }
        if (value instanceof CharSequence text) {
            return text.length();
        }
        if (value instanceof byte[] bytes) {
            return (int) Math.min(Integer.MAX_VALUE, (bytes.length + 2L) / 3 * 4);
        }
        if (value instanceof Date) {
            return DATE_LENGTH;
        }
        if (value instanceof BigInteger number) {
            return digits(number.bitLength()) + 1;
        }
        if (value instanceof BigDecimal number) {
            return digits(number.unscaledValue().bitLength()) + DECIMAL_EXTRA;
        }
        if (value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte
                || value instanceof Double || value instanceof Float) {
            return NUMBER_LENGTH;
        }
        if (value instanceof Number || value instanceof Character || value instanceof Enum<?>
                || value instanceof java.util.UUID) {
            return value.toString().length();
        }
        return -1;
    }

    /**
     * Returns the most decimal digits that a whole number of a number of bits has.
     */
    private static int digits(final int bits) {
        return (int) Math.min(Integer.MAX_VALUE - DECIMAL_EXTRA, (long) (bits * LOG10_2) + 1);
    }

    /**
     * Counts the characters of a text that the walk makes anew from values of its input, such as the text of a key
     * that is a list or map.
     *
     * @param length the number of characters
     * @throws IllegalArgumentException if the walk made more than {@link Conversions#MAX_KEY_TEXT} characters
     */
    public void countText(final long length) {
        this.text += length;
        if (this.text > Conversions.MAX_KEY_TEXT) {
            throw Conversions.keyTextTooLong();
        }
    }

    /**
     * Returns how many characters {@link #countText(long)} accepts before it stops the walk.
     *
     * @return the characters left, at least 0
     */
    public long remainingText() {
        return Math.max(0, Conversions.MAX_KEY_TEXT - this.text);
    }

    /**
     * The result of a list or map in a walk of {@link #run(Function)}, from the moment the walk enters the list or
     * map; the result is {@code null} until the walk leaves it.
     */
    public static final class Made {

        /** The result, or {@code null} while the list or map is being walked. */
        @Nullable
        private Object result;

        /** The levels of lists and maps of the result. */
        private int levels;

        /** The values below the result, counted once per place. */
        private long values;

        /**
         * Creates a record whose list or map is being walked.
         */
        private Made() {
            // Filled in by finish
        }

        /**
         * Returns the result.
         *
         * @return the result; never {@code null} once {@link #earlier(Object, int)} returned the record
         */
        @NotNull
        public Object result() {
            return Objects.requireNonNull(this.result);
        }

        /**
         * Returns the levels of lists and maps of the result, 1 for one without lists and maps inside.
         *
         * @return the levels
         */
        public int levels() {
            return this.levels;
        }

        /**
         * Returns the values below the result, each list, map and other value counted once per place.
         *
         * @return the values
         */
        public long values() {
            return this.values;
        }
    }
}
