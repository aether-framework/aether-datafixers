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

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * The deep copy of a Gson tree that {@code set}, {@code remove} and the merge methods of the Gson adapter make of the
 * object or array they change.
 *
 * <p>It gives the same result as {@link JsonElement#deepCopy()}: every array and object is new, primitives and
 * {@code JsonNull} are kept, since Gson does not change them in place. Unlike {@code deepCopy}, it calls itself
 * only for small data, at most {@value #MAX_FAST_DEPTH} levels deep and up to {@link Repeats#TRACKED_AFTER} values;
 * other data it copies with its own list of the open arrays and objects. So it needs a small amount of stack at every
 * depth, and it applies the limits of {@link Conversions}.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are stateless and can be called from any thread, as long as the input is not changed meanwhile.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.1
 */
@ApiStatus.Internal
public final class GsonTrees {

    /**
     * The number of levels that the copy of small data follows by calling itself. Below that level, and once more than
     * {@link Repeats#TRACKED_AFTER} values were copied, the copy starts again with its own list of open levels.
     */
    private static final int MAX_FAST_DEPTH = 32;

    /**
     * Private constructor, this class has only static methods.
     */
    private GsonTrees() {
        // Static methods only
    }

    /**
     * Copies an array and everything below it.
     *
     * @param array the array; must not be {@code null}
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if arrays and objects are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, or if the ones that occur more than once would be
     *                                  copied with more than {@link Conversions#MAX_REPEATED_VALUES} values again
     */
    @NotNull
    public static JsonArray copy(@NotNull final JsonArray array) {
        return (JsonArray) copyTree(array);
    }

    /**
     * Copies an object and everything below it.
     *
     * @param object the object; must not be {@code null}
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if arrays and objects are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, or if the ones that occur more than once would be
     *                                  copied with more than {@link Conversions#MAX_REPEATED_VALUES} values again
     */
    @NotNull
    public static JsonObject copy(@NotNull final JsonObject object) {
        return (JsonObject) copyTree(object);
    }

    /**
     * Copies an array or object and everything below it.
     *
     * @param root the array or object
     * @return the copy
     */
    @NotNull
    private static JsonElement copyTree(@NotNull final JsonElement root) {
        final JsonElement fast = copySmall(root, 0, new int[1]);
        return fast != null ? fast : copyLarge(root);
    }

    /**
     * Copies small data by calling itself for each level, which is faster than keeping a list of open levels.
     *
     * <p>It gives up, by returning {@code null}, as soon as the data is deeper than {@link #MAX_FAST_DEPTH} levels or
     * holds more than {@link Repeats#TRACKED_AFTER} values, so that it needs little stack and never copies a list or
     * map that contains itself without end.</p>
     *
     * @param source the array or object
     * @param depth  the number of arrays and objects around it
     * @param copied the number of values copied so far, in its only element
     * @return the copy, or {@code null} if the data is too large for this copy
     */
    @Nullable
    private static JsonElement copySmall(@NotNull final JsonElement source, final int depth, final int @NotNull [] copied) {
        if (depth > MAX_FAST_DEPTH) {
            return null;
        }
        if (source instanceof JsonObject object) {
            final JsonObject copy = new JsonObject();
            for (final Map.Entry<String, JsonElement> entry : object.entrySet()) {
                if (++copied[0] > Repeats.TRACKED_AFTER) {
                    return null;
                }
                JsonElement value = entry.getValue();
                if (value instanceof JsonObject || value instanceof JsonArray) {
                    value = copySmall(value, depth + 1, copied);
                    if (value == null) {
                        return null;
                    }
                }
                copy.add(entry.getKey(), value);
            }
            return copy;
        }
        final JsonArray array = (JsonArray) source;
        final JsonArray copy = new JsonArray(array.size());
        for (final JsonElement element : array) {
            if (++copied[0] > Repeats.TRACKED_AFTER) {
                return null;
            }
            JsonElement value = element;
            if (value instanceof JsonObject || value instanceof JsonArray) {
                value = copySmall(value, depth + 1, copied);
                if (value == null) {
                    return null;
                }
            }
            copy.add(value);
        }
        return copy;
    }

    /**
     * Copies data of any size with its own list of the open arrays and objects.
     *
     * @param root the array or object
     * @return the copy
     */
    @NotNull
    private static JsonElement copyLarge(@NotNull final JsonElement root) {
        final Repeats repeats = new Repeats();
        final Deque<Level> open = new ArrayDeque<>();
        final JsonElement copy = enter(root, open, repeats);
        while (!open.isEmpty()) {
            final Level level = open.peek();
            if (!level.children.hasNext()) {
                open.pop();
                repeats.leave(level.source, level.repeated);
                continue;
            }
            repeats.count();
            if (level.target instanceof JsonObject object) {
                @SuppressWarnings("unchecked")
                final Map.Entry<String, JsonElement> entry = (Map.Entry<String, JsonElement>) level.children.next();
                final JsonElement value = entry.getValue();
                object.add(entry.getKey(), isContainer(value) ? enter(value, open, repeats) : value);
            } else {
                final JsonElement element = (JsonElement) level.children.next();
                ((JsonArray) level.target).add(isContainer(element) ? enter(element, open, repeats) : element);
            }
        }
        return copy;
    }

    /**
     * Opens the copy of an array or object. The empty copy is returned at once and filled when its level comes up.
     */
    @NotNull
    private static JsonElement enter(@NotNull final JsonElement source,
                                     @NotNull final Deque<Level> open,
                                     @NotNull final Repeats repeats) {
        Conversions.checkDepth(open.size());
        final boolean repeated = repeats.enter(source, open);
        final Level level;
        if (source instanceof JsonObject object) {
            level = new Level(source, new JsonObject(), object.entrySet().iterator(), repeated);
        } else {
            final JsonArray array = (JsonArray) source;
            level = new Level(source, new JsonArray(array.size()), array.iterator(), repeated);
        }
        open.push(level);
        return level.target;
    }

    /**
     * Tells whether a value is an array or object.
     */
    private static boolean isContainer(@NotNull final JsonElement value) {
        return value instanceof JsonObject || value instanceof JsonArray;
    }

    /**
     * An array or object whose children are being copied.
     *
     * @param source   the original
     * @param target   the copy
     * @param children the children of the original that are left
     * @param repeated whether the original was reached before, see {@link Repeats#enter(Object, Iterable)}
     */
    private record Level(@NotNull JsonElement source, @NotNull JsonElement target, @NotNull Iterator<?> children,
                         boolean repeated) implements Repeats.Open {
    }
}
