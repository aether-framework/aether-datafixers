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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ContainerNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * The deep copy of a Jackson tree that {@code set}, {@code remove} and the merge methods of the Jackson adapters make
 * of the object or array they change.
 *
 * <p>It gives the same result as {@link JsonNode#deepCopy()}: every array and object is new and made by the node
 * factory of its original, value nodes are kept, since Jackson does not change them in place. Unlike
 * {@code deepCopy}, it calls itself only for small data, at most {@value #MAX_FAST_DEPTH} levels deep and up to
 * {@link Repeats#TRACKED_AFTER} values; other data it copies with its own list of the open arrays and objects. So it
 * needs a small amount of stack at every depth, and it applies the limits of {@link Conversions}.</p>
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
public final class JacksonTrees {

    /**
     * The number of levels that the copy of small data follows by calling itself. Below that level, and once more than
     * {@link Repeats#TRACKED_AFTER} values were copied, the copy starts again with its own list of open levels.
     */
    private static final int MAX_FAST_DEPTH = 32;

    /**
     * Private constructor, this class has only static methods.
     */
    private JacksonTrees() {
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
    public static ArrayNode copy(@NotNull final ArrayNode array) {
        return (ArrayNode) copyTree(array);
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
    public static ObjectNode copy(@NotNull final ObjectNode object) {
        return (ObjectNode) copyTree(object);
    }

    /**
     * Copies an array or object and everything below it.
     *
     * @param root the array or object
     * @return the copy
     */
    @NotNull
    private static JsonNode copyTree(@NotNull final ContainerNode<?> root) {
        final JsonNode fast = copySmall(root, 0, new int[1]);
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
    private static JsonNode copySmall(@NotNull final JsonNode source, final int depth, final int @NotNull [] copied) {
        if (depth > MAX_FAST_DEPTH) {
            return null;
        }
        if (source instanceof ObjectNode object) {
            final ObjectNode copy = object.objectNode();
            for (final Map.Entry<String, JsonNode> entry : object.properties()) {
                if (++copied[0] > Repeats.TRACKED_AFTER) {
                    return null;
                }
                JsonNode value = entry.getValue();
                if (value instanceof ContainerNode<?>) {
                    value = copySmall(value, depth + 1, copied);
                    if (value == null) {
                        return null;
                    }
                }
                copy.set(entry.getKey(), value);
            }
            return copy;
        }
        final ArrayNode array = (ArrayNode) source;
        final ArrayNode copy = array.arrayNode(array.size());
        for (final JsonNode element : array) {
            if (++copied[0] > Repeats.TRACKED_AFTER) {
                return null;
            }
            JsonNode value = element;
            if (value instanceof ContainerNode<?>) {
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
    private static JsonNode copyLarge(@NotNull final ContainerNode<?> root) {
        final Repeats repeats = new Repeats();
        final Deque<Level> open = new ArrayDeque<>();
        final JsonNode copy = enter(root, open, repeats);
        while (!open.isEmpty()) {
            final Level level = open.peek();
            if (!level.children.hasNext()) {
                open.pop();
                repeats.leave(level.source, level.repeated);
                continue;
            }
            repeats.count();
            if (level.target instanceof ObjectNode object) {
                @SuppressWarnings("unchecked")
                final Map.Entry<String, JsonNode> entry = (Map.Entry<String, JsonNode>) level.children.next();
                final JsonNode value = entry.getValue();
                object.set(entry.getKey(), value instanceof ContainerNode<?> container
                        ? enter(container, open, repeats) : value);
            } else {
                final JsonNode element = (JsonNode) level.children.next();
                ((ArrayNode) level.target).add(element instanceof ContainerNode<?> container
                        ? enter(container, open, repeats) : element);
            }
        }
        return copy;
    }

    /**
     * Opens the copy of an array or object. The empty copy is returned at once and filled when its level comes up.
     */
    @NotNull
    private static JsonNode enter(@NotNull final ContainerNode<?> source,
                                  @NotNull final Deque<Level> open,
                                  @NotNull final Repeats repeats) {
        Conversions.checkDepth(open.size());
        final boolean repeated = repeats.enter(source, open);
        final Level level;
        if (source instanceof ObjectNode object) {
            level = new Level(source, object.objectNode(), object.fields(), repeated);
        } else {
            final ArrayNode array = (ArrayNode) source;
            level = new Level(source, array.arrayNode(array.size()), array.elements(), repeated);
        }
        open.push(level);
        return level.target;
    }

    /**
     * An array or object whose children are being copied.
     *
     * @param source   the original
     * @param target   the copy
     * @param children the children of the original that are left
     * @param repeated whether the original was reached before, see {@link Repeats#enter(Object, Iterable)}
     */
    private record Level(@NotNull JsonNode source, @NotNull JsonNode target, @NotNull Iterator<?> children,
                         boolean repeated) implements Repeats.Open {
    }
}
