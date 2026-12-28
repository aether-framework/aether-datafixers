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

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The lists and maps of one conversion or copy, told apart by identity, never by {@code equals} or {@code hashCode},
 * which would not end for one that contains itself.
 *
 * <p>It refuses a list or map that contains itself, and counts the values below lists and maps that were reached
 * before, up to {@link Conversions#MAX_REPEATED_VALUES}. Most data is small and holds no list or map twice, so the
 * table of lists and maps is made only when a list or map is entered after more than {@link #TRACKED_AFTER} values
 * were copied. The lists and maps that are open at that moment go into the table first, so that a list or map that
 * contains itself is still refused. A list or map whose first copy was finished before the table was made is
 * counted from its third copy on, so that at most {@link #TRACKED_AFTER} values and two copies of one list or map
 * are made without being counted.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An instance is used for one conversion or copy on one thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.1
 */
@ApiStatus.Internal
public final class Repeats {

    /**
     * The number of values that are copied before lists and maps are told apart by identity.
     */
    public static final int TRACKED_AFTER = 10_000;

    /**
     * The number of values copied so far, counted up to one more than {@link #TRACKED_AFTER}.
     */
    private int counted;

    /**
     * Each list or map that was reached, mapped to whether it is open, that is, whether it is being copied right now;
     * {@code null} until the first list or map entered after more than {@link #TRACKED_AFTER} values.
     */
    private Map<Object, Boolean> reached;

    /**
     * Creates the table for one conversion or copy; it tells lists and maps apart only after
     * {@link #TRACKED_AFTER} values.
     */
    public Repeats() {
        // Nothing to set up before the first value
    }

    /**
     * The number of lists and maps on the current path that were reached before.
     */
    private int repeats;

    /**
     * The number of values copied inside lists and maps that were reached before.
     */
    private int repeatedValues;

    /**
     * Starts the copy of a list or map.
     *
     * @param collection the list or map; must not be {@code null}
     * @param open       the lists and maps that are open around it; must not be {@code null}
     * @return whether it was reached before; to be passed to {@link #leave(Object, boolean)}
     * @throws IllegalArgumentException if it contains itself
     */
    public boolean enter(@NotNull final Object collection, @NotNull final Iterable<? extends Open> open) {
        if (this.reached == null) {
            if (this.counted <= TRACKED_AFTER) {
                return false;
            }
            this.reached = new IdentityHashMap<>();
            for (final Open around : open) {
                this.reached.put(around.source(), Boolean.TRUE);
            }
        }
        final Boolean wasOpen = this.reached.put(collection, Boolean.TRUE);
        if (wasOpen == null) {
            return false;
        }
        if (wasOpen) {
            throw Conversions.containsItself();
        }
        this.repeats++;
        return true;
    }

    /**
     * Counts one value of the current list or map.
     *
     * @throws IllegalArgumentException if more than {@link Conversions#MAX_REPEATED_VALUES} values were copied again
     */
    public void count() {
        if (this.counted <= TRACKED_AFTER) {
            this.counted++;
        }
        if (this.repeats > 0 && ++this.repeatedValues > Conversions.MAX_REPEATED_VALUES) {
            throw Conversions.repeatsTooMuch();
        }
    }

    /**
     * Ends the copy of a list or map.
     *
     * @param collection the list or map; must not be {@code null}
     * @param repeated   the result of {@link #enter(Object, Iterable)}
     */
    public void leave(@NotNull final Object collection, final boolean repeated) {
        if (this.reached == null) {
            return;
        }
        if (repeated) {
            this.repeats--;
        }
        this.reached.put(collection, Boolean.FALSE);
    }

    /**
     * A list or map that is being copied, as the walk that copies it keeps it.
     *
     * <p><b>Internal:</b> this interface is no API and can change in every release.</p>
     */
    @ApiStatus.Internal
    public interface Open {

        /**
         * Returns the list or map that is being copied.
         *
         * @return the list or map; never {@code null}
         */
        @NotNull
        Object source();
    }
}
