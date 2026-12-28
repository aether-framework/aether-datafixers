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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * The deep copy of a Jackson tree that {@code set}, {@code remove} and the merge methods of the Jackson adapters make
 * of the object or array they change.
 *
 * <p>It gives the same result as {@link JsonNode#deepCopy()}: every array and object is new and made by the node
 * factory of its original, value nodes are kept, since Jackson does not change them in place. An array or object that
 * occurs in several places is copied at each place, as {@code deepCopy} does; the parsers of Jackson never share them,
 * so only program code can. Unlike {@code deepCopy}, the copy calls itself only for the first {@value #MAX_FAST_DEPTH} levels and copies
 * deeper levels with its own list of the open arrays and objects, so it needs a small amount of stack at every depth.
 * It follows at most {@link Conversions#MAX_DEPTH} levels.</p>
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
     * The number of levels that the copy follows by calling itself. Deeper levels are copied with a list of the open
     * arrays and objects, starting where the calls stopped.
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
     * @throws IllegalArgumentException if arrays and objects are nested deeper than {@link Conversions#MAX_DEPTH} or
     *                                  one of them contains itself
     */
    @NotNull
    public static ArrayNode copy(@NotNull final ArrayNode array) {
        return (ArrayNode) copyNear(array, 0);
    }

    /**
     * Copies an object and everything below it.
     *
     * @param object the object; must not be {@code null}
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if arrays and objects are nested deeper than {@link Conversions#MAX_DEPTH} or
     *                                  one of them contains itself
     */
    @NotNull
    public static ObjectNode copy(@NotNull final ObjectNode object) {
        return (ObjectNode) copyNear(object, 0);
    }

    /**
     * Copies an array or object near the root by calling itself for each level, which is faster than keeping a list
     * of open levels. An array or object below {@link #MAX_FAST_DEPTH} levels is copied by {@link #copyDeep}.
     *
     * @param source the array or object
     * @param depth  the number of arrays and objects around it
     * @return the copy
     */
    @NotNull
    private static JsonNode copyNear(@NotNull final JsonNode source, final int depth) {
        if (depth >= MAX_FAST_DEPTH) {
            return copyDeep(source, depth);
        }
        if (source instanceof ObjectNode object) {
            final ObjectNode copy = object.objectNode();
            for (final Map.Entry<String, JsonNode> entry : object.properties()) {
                final JsonNode value = entry.getValue();
                copy.set(entry.getKey(), isContainer(value) ? copyNear(value, depth + 1) : value);
            }
            return copy;
        }
        final ArrayNode array = (ArrayNode) source;
        final ArrayNode copy = array.arrayNode(array.size());
        for (final JsonNode element : array) {
            copy.add(isContainer(element) ? copyNear(element, depth + 1) : element);
        }
        return copy;
    }

    /**
     * Copies an array or object deep in a tree with its own list of the open arrays and objects.
     *
     * @param root  the array or object
     * @param depth the number of arrays and objects around it
     * @return the copy
     */
    @NotNull
    private static JsonNode copyDeep(@NotNull final JsonNode root, final int depth) {
        final Deque<Level> open = new ArrayDeque<>();
        final JsonNode copy = enter(root, open, depth);
        while (!open.isEmpty()) {
            final Level level = open.peek();
            if (!level.children.hasNext()) {
                open.pop();
                continue;
            }
            if (level.target instanceof ObjectNode object) {
                @SuppressWarnings("unchecked")
                final Map.Entry<String, JsonNode> entry = (Map.Entry<String, JsonNode>) level.children.next();
                final JsonNode value = entry.getValue();
                object.set(entry.getKey(), isContainer(value) ? enter(value, open, depth) : value);
            } else {
                final JsonNode element = (JsonNode) level.children.next();
                ((ArrayNode) level.target).add(isContainer(element) ? enter(element, open, depth) : element);
            }
        }
        return copy;
    }

    /**
     * Opens the copy of an array or object. The empty copy is returned at once and filled when its level comes up.
     */
    @NotNull
    private static JsonNode enter(@NotNull final JsonNode source, @NotNull final Deque<Level> open,
                                     final int depth) {
        Conversions.checkDepth(depth + open.size(), open);
        final Level level;
        if (source instanceof ObjectNode object) {
            level = new Level(source, object.objectNode(), object.properties().iterator());
        } else {
            final ArrayNode array = (ArrayNode) source;
            level = new Level(source, array.arrayNode(array.size()), array.iterator());
        }
        open.push(level);
        return level.target;
    }

    /**
     * Tells whether a value is an array or object.
     */
    private static boolean isContainer(@NotNull final JsonNode value) {
        return value instanceof ContainerNode<?>;
    }

    /**
     * An array or object whose children are being copied.
     *
     * @param source   the original
     * @param target   the copy
     * @param children the children of the original that are left
     */
    private record Level(@NotNull JsonNode source, @NotNull JsonNode target, @NotNull Iterator<?> children)
            implements Repeats.Open {
    }
}
