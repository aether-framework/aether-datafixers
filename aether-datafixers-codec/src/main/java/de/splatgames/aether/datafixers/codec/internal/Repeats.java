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
 * before, up to {@link Conversions#MAX_REPEATED_VALUES}. The table of lists and maps is made when the first one is
 * entered, so that a copy of a single value costs nothing extra.</p>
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
     * Each list or map that was reached, mapped to whether it is open, that is, whether it is being copied right now.
     */
    private Map<Object, Boolean> reached;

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
     * @return whether it was reached before; to be passed to {@link #leave(Object, boolean)}
     * @throws IllegalArgumentException if it contains itself
     */
    public boolean enter(@NotNull final Object collection) {
        if (this.reached == null) {
            this.reached = new IdentityHashMap<>();
        }
        final Boolean open = this.reached.put(collection, Boolean.TRUE);
        if (open == null) {
            return false;
        }
        if (open) {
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
        if (this.repeats > 0 && ++this.repeatedValues > Conversions.MAX_REPEATED_VALUES) {
            throw Conversions.repeatsTooMuch();
        }
    }

    /**
     * Ends the copy of a list or map.
     *
     * @param collection the list or map; must not be {@code null}
     * @param repeated   the result of {@link #enter(Object)}
     */
    public void leave(@NotNull final Object collection, final boolean repeated) {
        if (repeated) {
            this.repeats--;
        }
        this.reached.put(collection, Boolean.FALSE);
    }
}
