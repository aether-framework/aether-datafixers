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
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The copies of the lists and maps of one conversion or copy, found by the identity of the original, never by
 * {@code equals} or {@code hashCode}, which would not end for a list or map that contains itself.
 *
 * <p>A table made with {@link #Copies()} copies each list or map of the input once. A list or map that occurs in several places of the input, such as
 * the target of a YAML alias or one default map that a fix puts into many entries, gets one copy, and each of its
 * places in the result refers to that copy. The result therefore holds the same sharing as the input, and never shares
 * a list or map with the input itself. Time and memory grow with the number of distinct lists and maps, not with the
 * number of places they occur in. A list or map that is reached again while it is still being copied contains
 * itself, and is refused.</p>
 *
 * <p>A table made with {@link #Copies(boolean) Copies(false)} keeps no earlier copy: a list or map that is reached again
 * after its copy closed is copied once more for that place, so that the result shares no list or map at all, as in
 * 0.5.0. It still refuses a list or map that contains itself. A caller uses it only when it has counted that the result
 * stays small, see {@link Materialized}.</p>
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
public final class Copies {

    /**
     * Each list or map that was reached, mapped to its copy.
     */
    private final Map<Object, Copy> copies = new IdentityHashMap<>();

    /**
     * Whether a list or map that is reached again takes its earlier copy, rather than a new copy for that place.
     */
    private final boolean keepSharing;

    /**
     * Creates the table for one conversion or copy that keeps the sharing of its input.
     */
    public Copies() {
        this(true);
    }

    /**
     * Creates the table for one conversion or copy.
     *
     * @param keepSharing whether a list or map that is reached again takes its earlier copy; if {@code false}, each
     *                    place gets a copy of its own
     */
    public Copies(final boolean keepSharing) {
        this.keepSharing = keepSharing;
    }

    /**
     * Opens a list or map of the input, or finds its earlier copy.
     *
     * @param source the list or map of the input; must not be {@code null}
     * @param target its new, still empty copy, or {@code null} if the copy is made only when it is complete
     * @return a new, open {@link Copy} the first time {@code source} is reached, or each time if this table keeps no
     *         sharing; else its earlier, closed copy
     * @throws IllegalArgumentException if {@code source} is still open, that is, if it contains itself
     */
    @NotNull
    public Copy open(@NotNull final Object source, @Nullable final Object target) {
        final Copy fresh = new Copy(target);
        final Copy earlier = this.copies.put(source, fresh);
        if (earlier == null) {
            return fresh;
        }
        if (earlier.open) {
            this.copies.put(source, earlier);
            throw Conversions.containsItself();
        }
        if (!this.keepSharing) {
            return fresh;
        }
        this.copies.put(source, earlier);
        return earlier;
    }

    /**
     * The copy of one list or map.
     */
    @ApiStatus.Internal
    public static final class Copy {

        /**
         * The copy; {@code null} while a copy that is made at its end is open.
         */
        @Nullable
        private Object target;

        /**
         * Whether the list or map is being copied right now.
         */
        private boolean open = true;

        /**
         * Creates an open copy.
         */
        private Copy(@Nullable final Object target) {
            this.target = target;
        }

        /**
         * Tells whether the list or map is being copied right now. An open copy was just made by
         * {@link Copies#open}, and its caller fills it.
         *
         * @return whether the copy is open
         */
        public boolean isOpen() {
            return this.open;
        }

        /**
         * Returns the copy.
         *
         * @return the copy; {@code null} only for an open copy that is made at its end
         */
        @Nullable
        public Object target() {
            return this.target;
        }

        /**
         * Closes the copy once all of its children are copied.
         *
         * @param target the complete copy; may be {@code null}
         */
        public void close(@Nullable final Object target) {
            this.target = target;
            this.open = false;
        }
    }

    /**
     * A list or map that a walk over the data has opened.
     */
    @ApiStatus.Internal
    public interface Open {

        /**
         * Returns the list or map of the input.
         *
         * @return the list or map; never {@code null}
         */
        @NotNull
        Object source();
    }
}
