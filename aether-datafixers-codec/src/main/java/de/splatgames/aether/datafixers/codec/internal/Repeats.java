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

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * The lists and maps of one conversion or copy, told apart by identity, never by {@code equals} or {@code hashCode},
 * which would not end for one that contains itself.
 *
 * <p>It refuses a list or map that contains itself, and counts the values below lists and maps that were reached
 * before, up to {@link Conversions#MAX_REPEATED_VALUES}.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An instance is used for one conversion or copy on one thread.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class Repeats {

    /**
     * The lists and maps that are being copied, from the root down to the current one.
     */
    private final Set<Object> open = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * The lists and maps that were reached before.
     */
    private final Set<Object> reached = Collections.newSetFromMap(new IdentityHashMap<>());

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
     * @param collection the list or map
     * @return whether it was reached before; to be passed to {@link #leave(Object, boolean)}
     * @throws IllegalArgumentException if it contains itself
     */
    public boolean enter(@NotNull final Object collection) {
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
     * @param collection the list or map
     * @param repeated   the result of {@link #enter(Object)}
     */
    public void leave(@NotNull final Object collection, final boolean repeated) {
        if (repeated) {
            this.repeats--;
        }
        this.open.remove(collection);
    }
}
