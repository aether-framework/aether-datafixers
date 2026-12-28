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
import java.util.Set;
import java.util.function.Function;

/**
 * The limits of one copy or conversion for lists and maps that occur more than once, and for depth.
 *
 * <p>A walk starts in a fast mode that only counts and notes each list and map it enters, with the number of values
 * it had met then and when it left it. As long as it meets at most {@link #FAST_VALUES} values of lists and maps,
 * nothing in it can repeat more than the limits allow, and no identity sets are needed. When it goes beyond this
 * count or deeper than {@link Conversions#MAX_DEPTH}, it changes to the exact mode in place and goes on where it is:
 * from its notes it learns which lists and maps it reached more than once and how many values it walked below
 * them, as the exact mode would have counted them. The exact mode tells lists and maps apart by identity, never by
 * {@code equals} or {@code hashCode}, which would not end for one that contains itself. It refuses a list or map
 * that contains itself and counts the values below lists and maps that were reached before up to
 * {@link Conversions#MAX_REPEATED_VALUES}. The count is the same whichever mode a value was met in.</p>
 *
 * <p>A walk of a tree of Gson or Jackson, started with {@link #runTree(Function)}, counts nothing and checks only the
 * depth. The parsers of these libraries never put one node in several places, so a shared node comes from the code of
 * a program, such as a fix that writes one default object into every entry, and is copied once per place as before.
 * A node that contains itself is nested without end and fails the depth check, which names it.</p>
 *
 * <p>A value that is no list or map is not counted: a copy or conversion makes it once, and every place of the value
 * shares the result. The walk remembers the result of a long value, such as the Base64 text of binary data, by
 * identity in both modes, so that the value is converted once for all its places. Only text that the walk makes
 * anew at each place counts, with {@link #countText(long)}, up to {@link Conversions#MAX_KEY_TEXT}: the text of a
 * map key that is a list, map or set, or of a key of an unknown class.</p>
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
     * The number of values that a walk in the fast mode may meet before it changes to the exact mode.
     */
    static final int FAST_VALUES = 10_000;

    /**
     * The number of notes that a walk in the fast mode has room for at first.
     */
    private static final int INITIAL_NOTES = 16;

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
     * Whether this walk counts the values below lists and maps that it reached before.
     */
    private final boolean counting;

    /**
     * The lists and maps of the current path of a walk that counts nothing.
     */
    @Nullable
    private Object[] treePath;

    /**
     * Whether this walk tells values apart by identity.
     */
    private boolean exact;

    /**
     * The lists and maps that the fast mode entered, in the order it entered them.
     */
    @Nullable
    private Object[] entered = new Object[INITIAL_NOTES];

    /**
     * For each list or map that the fast mode entered, the number of values it had met when it entered it.
     */
    @Nullable
    private int[] firstValue = new int[INITIAL_NOTES];

    /**
     * For each list or map that the fast mode entered, the number of values it had met when it left it, or -1 while
     * it is open.
     */
    @Nullable
    private int[] endValue = new int[INITIAL_NOTES];

    /**
     * The number of lists and maps that the fast mode entered.
     */
    private int notes;

    /**
     * The notes of the lists and maps of the current path in the fast mode, from the root down to the current one.
     */
    @Nullable
    private int[] path = new int[INITIAL_NOTES];

    /**
     * The number of lists and maps on the current path in the fast mode.
     */
    private int depth;

    /**
     * The lists and maps on the current path that the fast mode had reached before; the exact mode counts them as
     * repeated until it leaves them.
     */
    @Nullable
    private Set<Object> repeatedOnPath;

    /**
     * The lists and maps that are being walked, from the root down to the current one; only in the exact mode.
     */
    @Nullable
    private Set<Object> open;

    /**
     * The lists and maps that were reached before; only in the exact mode.
     */
    @Nullable
    private Set<Object> reached;

    /**
     * The values that were reached before, with their result; created with the first one.
     */
    @Nullable
    private Map<Object, Object> leaves;

    /**
     * The keys that were reached before, with their text; created with the first one.
     */
    @Nullable
    private Map<Object, String> keys;

    /**
     * In the fast mode, the values met; in the exact mode, the values met below lists and maps reached before.
     */
    private int values;

    /**
     * The characters that {@link #countText(long)} counted.
     */
    private long text;

    /**
     * The number of lists and maps on the current path that were reached before.
     */
    private int repeats;

    /**
     * Creates the state of one walk, in the fast mode.
     *
     * @param counting whether the walk counts the values below lists and maps that it reached before
     */
    private Repeats(final boolean counting) {
        this.counting = counting;
        if (!counting) {
            this.treePath = new Object[INITIAL_NOTES];
            this.entered = null;
            this.firstValue = null;
            this.endValue = null;
            this.path = null;
        }
    }

    /**
     * Runs a walk, as the walk that runs on this thread.
     *
     * @param walk the walk
     * @param <R>  the type of the result
     * @return the result of the walk
     * @throws IllegalArgumentException if the walk reaches a limit
     */
    public static <R> R run(@NotNull final Function<Repeats, R> walk) {
        return run(true, walk);
    }

    /**
     * Runs a walk of a tree of Gson or Jackson, which checks only the depth, as the walk that runs on this thread.
     *
     * @param walk the walk
     * @param <R>  the type of the result
     * @return the result of the walk
     * @throws IllegalArgumentException if the walk goes deeper than {@link Conversions#MAX_DEPTH}
     */
    public static <R> R runTree(@NotNull final Function<Repeats, R> walk) {
        return run(false, walk);
    }

    /**
     * Runs a walk as the walk that runs on this thread.
     */
    private static <R> R run(final boolean counting, @NotNull final Function<Repeats, R> walk) {
        Preconditions.checkNotNull(walk, "walk must not be null");
        final Repeats outer = CURRENT.get();
        try {
            final Repeats repeats = new Repeats(counting);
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
     * @return the innermost walk of {@link #run(Function)} on this thread, or {@code null} outside of one
     */
    @Nullable
    public static Repeats current() {
        return CURRENT.get();
    }

    /**
     * Changes to the exact mode. The lists and maps that the fast mode entered become the ones reached so far, and the
     * values that it met below the ones it reached more than once are counted.
     *
     * @throws IllegalArgumentException if a list or map on the current path contains itself, or if the values met
     *                                  below repeated lists and maps are more than
     *                                  {@link Conversions#MAX_REPEATED_VALUES}
     */
    private void becomeExact() {
        this.exact = true;
        this.open = Collections.newSetFromMap(new IdentityHashMap<>());
        this.reached = Collections.newSetFromMap(new IdentityHashMap<>());
        final boolean[] repeated = new boolean[this.notes];
        long counted = 0;
        int coveredTo = 0;
        for (int i = 0; i < this.notes; i++) {
            if (this.reached.add(this.entered[i])) {
                continue;
            }
            repeated[i] = true;
            // The notes are in the order of entry, so the ranges of values nest or follow each other
            final int end = this.endValue[i] >= 0 ? this.endValue[i] : this.values;
            final int from = Math.max(this.firstValue[i], coveredTo);
            if (end > from) {
                counted += end - from;
            }
            coveredTo = Math.max(coveredTo, end);
        }
        for (int k = 0; k < this.depth; k++) {
            final int note = this.path[k];
            final Object collection = this.entered[note];
            if (!this.open.add(collection)) {
                throw Conversions.containsItself();
            }
            if (repeated[note]) {
                this.repeats++;
                if (this.repeatedOnPath == null) {
                    this.repeatedOnPath = Collections.newSetFromMap(new IdentityHashMap<>());
                }
                this.repeatedOnPath.add(collection);
            }
        }
        this.entered = null;
        this.firstValue = null;
        this.endValue = null;
        this.path = null;
        this.values = (int) Math.min(Integer.MAX_VALUE, counted);
        if (this.values > Conversions.MAX_REPEATED_VALUES) {
            throw Conversions.repeatsTooMuch();
        }
    }

    /**
     * Checks the depth of a list or map that is about to be walked.
     *
     * @param depth the number of lists and maps around it
     * @throws IllegalArgumentException if it is {@link Conversions#MAX_DEPTH} or more, or if a list or map on the
     *                                  path contains itself
     */
    public void checkDepth(final int depth) {
        if (depth >= Conversions.MAX_DEPTH && !this.counting) {
            final Set<Object> onPath = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int k = 0; k < this.depth; k++) {
                if (!onPath.add(this.treePath[k])) {
                    throw Conversions.containsItself();
                }
            }
            throw Conversions.tooDeep();
        }
        if (depth >= Conversions.MAX_DEPTH) {
            if (!this.exact) {
                becomeExact();
            }
            throw Conversions.tooDeep();
        }
    }

    /**
     * Starts the walk of a list or map.
     *
     * @param collection the list or map
     * @return whether it was reached before; to be passed to {@link #leave(Object, boolean)}
     * @throws IllegalArgumentException if it contains itself
     */
    public boolean enter(@NotNull final Object collection) {
        if (!this.counting) {
            if (this.depth == this.treePath.length) {
                this.treePath = Arrays.copyOf(this.treePath, this.depth * 2);
            }
            this.treePath[this.depth++] = collection;
            return false;
        }
        if (!this.exact) {
            note(collection);
            return false;
        }
        if (!this.open.add(collection)) {
            throw Conversions.containsItself();
        }
        final boolean repeated = !this.reached.add(collection);
        if (repeated) {
            this.repeats++;
        }
        return repeated;
    }

    /**
     * Notes a list or map that the fast mode enters.
     */
    private void note(@NotNull final Object collection) {
        if (this.notes == this.entered.length) {
            final int size = this.notes * 2;
            this.entered = Arrays.copyOf(this.entered, size);
            this.firstValue = Arrays.copyOf(this.firstValue, size);
            this.endValue = Arrays.copyOf(this.endValue, size);
        }
        if (this.depth == this.path.length) {
            this.path = Arrays.copyOf(this.path, this.depth * 2);
        }
        this.entered[this.notes] = collection;
        this.firstValue[this.notes] = this.values;
        this.endValue[this.notes] = -1;
        this.path[this.depth++] = this.notes++;
    }

    /**
     * Counts one value of the current list or map.
     *
     * @throws IllegalArgumentException if more than {@link Conversions#MAX_REPEATED_VALUES} values were walked again
     */
    public void count() {
        if (!this.counting) {
            return;
        }
        if (!this.exact) {
            if (++this.values > FAST_VALUES) {
                becomeExact();
            }
        } else if (this.repeats > 0 && ++this.values > Conversions.MAX_REPEATED_VALUES) {
            throw Conversions.repeatsTooMuch();
        }
    }

    /**
     * Ends the walk of a list or map.
     *
     * @param collection the list or map
     * @param repeated   the result of {@link #enter(Object)}
     */
    public void leave(@NotNull final Object collection, final boolean repeated) {
        if (!this.counting) {
            this.treePath[--this.depth] = null;
            return;
        }
        if (!this.exact) {
            this.endValue[this.path[--this.depth]] = this.values;
            return;
        }
        if (repeated || this.repeatedOnPath != null && this.repeatedOnPath.remove(collection)) {
            this.repeats--;
        }
        this.open.remove(collection);
    }

    /**
     * Returns the result of a value that was reached before.
     *
     * @param leaf the value of the input
     * @return its earlier result, or {@code null} if it was not reached before
     */
    @Nullable
    public Object earlier(@NotNull final Object leaf) {
        return this.leaves != null ? this.leaves.get(leaf) : null;
    }

    /**
     * Records the result of a value that is reached for the first time, so that its other places share it.
     *
     * @param leaf   the value of the input
     * @param result its result
     */
    public void remember(@NotNull final Object leaf, @NotNull final Object result) {
        leaves().put(leaf, result);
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
        final Map<Object, Object> table = leaves();
        table.put(leaf, result);
        table.put(inner, result);
    }

    /**
     * Returns the table of values reached before, and creates it the first time.
     */
    @NotNull
    private Map<Object, Object> leaves() {
        if (this.leaves == null) {
            this.leaves = new IdentityHashMap<>();
        }
        return this.leaves;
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
}
