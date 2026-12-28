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
import java.util.Collections;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The limits of one copy or conversion for values that occur more than once, and for depth.
 *
 * <p>A walk first runs in a fast mode that only counts: as long as it meets at most {@link #FAST_VALUES} values of
 * lists and maps and at most {@link #FAST_TEXT} characters of texts, nothing in it can repeat more than the limits
 * allow, and no identity sets are needed. A walk that goes beyond these counts, or deeper than
 * {@link Conversions#MAX_DEPTH}, starts again in the exact mode with {@link #run(Function)}. The exact mode tells lists
 * and maps apart by identity, never by {@code equals} or {@code hashCode}, which would not end for one that contains
 * itself. It refuses a list or map that contains itself, counts the values below lists and maps that were reached
 * before up to {@link Conversions#MAX_REPEATED_VALUES}, and counts the characters of values that were reached
 * before up to {@link Conversions#MAX_REPEATED_TEXT}. A value counts with the length of its text, as
 * {@link #textLength(Object)} tells it: texts, numbers, binary values and dates alike. A value that is reached again
 * is converted once: the walk reuses its first result. Values whose text is shorter than
 * {@link Conversions#MIN_COUNTED_TEXT} characters are neither remembered nor counted, because each of their places
 * repeats at most that many characters, and each place is a value of the input.</p>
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
     * The number of values that a walk in the fast mode may meet before it starts again in the exact mode.
     */
    static final int FAST_VALUES = 10_000;

    /**
     * The number of characters of texts that a walk in the fast mode may meet before it starts again in the exact
     * mode.
     */
    static final long FAST_TEXT = 1_000_000;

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
     * Whether this walk tells values apart by identity.
     */
    private final boolean exact;

    /**
     * The lists and maps that are being walked, from the root down to the current one; only in the exact mode.
     */
    @Nullable
    private final Set<Object> open;

    /**
     * The lists and maps that were reached before; only in the exact mode.
     */
    @Nullable
    private final Set<Object> reached;

    /**
     * The values that were reached before, with their result and length; only in the exact mode.
     */
    @Nullable
    private final Map<Object, Leaf> leaves;

    /**
     * The keys that were reached before, with their text and length; only in the exact mode.
     */
    @Nullable
    private final Map<Object, Leaf> keys;

    /**
     * In the fast mode, the values met; in the exact mode, the values met below lists and maps reached before.
     */
    private int values;

    /**
     * In the fast mode, the characters met; in the exact mode, the characters of texts reached before.
     */
    private long text;

    /**
     * The number of lists and maps on the current path that were reached before.
     */
    private int repeats;

    /**
     * Creates the state of one walk.
     */
    private Repeats(final boolean exact) {
        this.exact = exact;
        this.open = exact ? Collections.newSetFromMap(new IdentityHashMap<>()) : null;
        this.reached = exact ? Collections.newSetFromMap(new IdentityHashMap<>()) : null;
        this.leaves = exact ? new IdentityHashMap<>() : null;
        this.keys = exact ? new IdentityHashMap<>() : null;
    }

    /**
     * Runs a walk in the fast mode, and again in the exact mode if the fast mode cannot decide.
     *
     * @param walk the walk; it must have no effect besides its result, because it may run twice
     * @param <R>  the type of the result
     * @return the result of the walk
     * @throws IllegalArgumentException if the walk in the exact mode reaches a limit
     */
    public static <R> R run(@NotNull final Function<Repeats, R> walk) {
        Preconditions.checkNotNull(walk, "walk must not be null");
        final Repeats outer = CURRENT.get();
        try {
            try {
                return within(walk, new Repeats(false));
            } catch (final Restart restart) {
                return within(walk, new Repeats(true));
            }
        } finally {
            if (outer == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(outer);
            }
        }
    }

    /**
     * Runs a walk as the current one of this thread.
     */
    private static <R> R within(@NotNull final Function<Repeats, R> walk, @NotNull final Repeats repeats) {
        CURRENT.set(repeats);
        return walk.apply(repeats);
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
     * Checks the depth of a list or map that is about to be walked.
     *
     * @param depth the number of lists and maps around it
     * @throws IllegalArgumentException if it is {@link Conversions#MAX_DEPTH} or more in the exact mode
     */
    public void checkDepth(final int depth) {
        if (depth >= Conversions.MAX_DEPTH) {
            throw this.exact ? Conversions.tooDeep() : Restart.INSTANCE;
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
        if (!this.exact) {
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
     * Counts one value of the current list or map.
     *
     * @throws IllegalArgumentException if more than {@link Conversions#MAX_REPEATED_VALUES} values were walked again
     */
    public void count() {
        if (!this.exact) {
            if (++this.values > FAST_VALUES) {
                throw Restart.INSTANCE;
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
        if (!this.exact) {
            return;
        }
        if (repeated) {
            this.repeats--;
        }
        this.open.remove(collection);
    }

    /**
     * Returns the result of a text or binary value that was reached before, and counts its length again.
     *
     * @param leaf the text or binary value of the input
     * @return its earlier result, or {@code null} if it was not reached before
     * @throws IllegalArgumentException if texts and binary values reached again have more than
     *                                  {@link Conversions#MAX_REPEATED_TEXT} characters or bytes
     */
    @Nullable
    public Object earlier(@NotNull final Object leaf) {
        return this.exact ? earlier(this.leaves, leaf) : null;
    }

    /**
     * Records the result of a text or binary value that is reached for the first time.
     *
     * @param leaf   the text or binary value of the input
     * @param result its result
     * @param length its number of characters or bytes
     */
    public void remember(@NotNull final Object leaf, @NotNull final Object result, final int length) {
        remember(this.leaves, leaf, result, length);
    }

    /**
     * Returns the text of a key that was reached before, such as a binary value, and counts its length again. Keys
     * have a table of their own, as the text of a key differs from the copy of the same value.
     *
     * @param key the key of the input
     * @return its earlier text, or {@code null} if it was not reached before
     * @throws IllegalArgumentException if texts and binary values reached again have more than
     *                                  {@link Conversions#MAX_REPEATED_TEXT} characters or bytes
     */
    @Nullable
    public String earlierKey(@NotNull final Object key) {
        return this.exact ? (String) earlier(this.keys, key) : null;
    }

    /**
     * Records the text of a key that is reached for the first time.
     *
     * @param key  the key of the input
     * @param text its text
     */
    public void rememberKey(@NotNull final Object key, @NotNull final String text) {
        remember(this.keys, key, text, text.length());
    }

    /**
     * Looks up a value in a table of the exact mode and counts its length again.
     */
    @Nullable
    private Object earlier(@NotNull final Map<Object, Leaf> table, @NotNull final Object leaf) {
        if (table.isEmpty()) {
            return null;
        }
        final Leaf earlier = table.get(leaf);
        if (earlier == null) {
            return null;
        }
        this.text += earlier.length;
        if (this.text > Conversions.MAX_REPEATED_TEXT) {
            throw Conversions.repeatsTooMuchText();
        }
        return earlier.result;
    }

    /**
     * Counts a value in the fast mode, or records it in a table of the exact mode.
     */
    private void remember(@Nullable final Map<Object, Leaf> table,
                          @NotNull final Object leaf,
                          @NotNull final Object result,
                          final int length) {
        if (!this.exact) {
            this.text += length;
            if (this.text > FAST_TEXT) {
                throw Restart.INSTANCE;
            }
            return;
        }
        if (this.repeats > 0) {
            // A value inside a list or map reached before that is not found again was made fresh by the source,
            // such as the key of a Gson object: this place repeats it all the same.
            this.text += length;
            if (this.text > Conversions.MAX_REPEATED_TEXT) {
                throw Conversions.repeatsTooMuchText();
            }
        }
        table.put(leaf, new Leaf(result, length));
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
     * Counts the characters of a text that the walk makes from values of its input, such as the text of a key that
     * is a list or map, against the limit of the mode.
     *
     * @param length the number of characters
     * @throws IllegalArgumentException if the exact mode goes beyond {@link Conversions#MAX_REPEATED_TEXT}
     */
    public void countText(final long length) {
        this.text += length;
        if (!this.exact) {
            if (this.text > FAST_TEXT) {
                throw Restart.INSTANCE;
            }
        } else if (this.text > Conversions.MAX_REPEATED_TEXT) {
            throw Conversions.repeatsTooMuchText();
        }
    }

    /**
     * Returns how many characters {@link #countText(long)} accepts before it stops the walk.
     *
     * @return the characters left in the limit of the mode, at least 0
     */
    public long remainingText() {
        return Math.max(0, (this.exact ? Conversions.MAX_REPEATED_TEXT : FAST_TEXT) - this.text);
    }

    /**
     * Remembers the result of a value under the value and under a second object that stands for the same value,
     * such as the text inside a node, so that the walk finds it again by either one. It counts once.
     *
     * @param leaf   the value
     * @param inner  the object inside the value, or the value itself
     * @param result the result of the value
     * @param length the length of its text, see {@link #textLength(Object)}
     */
    public void remember(@NotNull final Object leaf,
                         @NotNull final Object inner,
                         @NotNull final Object result,
                         final int length) {
        remember(this.leaves, leaf, result, length);
        if (this.exact && inner != leaf) {
            this.leaves.put(inner, this.leaves.get(leaf));
        }
    }

    /**
     * The result and length of a value that was reached.
     *
     * @param result the result
     * @param length the number of characters or bytes
     */
    private record Leaf(@NotNull Object result, int length) {
    }

    /**
     * Ends a walk in the fast mode, so that {@link #run(Function)} starts it again in the exact mode. It has no stack
     * trace, as it never leaves this class.
     */
    private static final class Restart extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /**
         * The only instance.
         */
        static final Restart INSTANCE = new Restart();

        private Restart() {
            super(null, null, false, false);
        }
    }
}
