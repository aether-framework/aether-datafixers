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
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.base.Preconditions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.Iterator;
import java.util.Map;

/**
 * Copies a tree of Jackson within one format, as {@link TreeCopy} does, with the recursion of the first levels written
 * for Jackson nodes.
 *
 * <p>The code of the first levels is the same as in {@link TreeCopy}, but a class of its own: the virtual machine then
 * optimizes it for the nodes of Jackson alone, also in a program that copies trees of Gson as well. Deeper levels are
 * copied by {@link TreeCopy#walkBelow(TreeCopy.Shape, Object, int, Object[], int)}, with the same limits.</p>
 *
 * <p><b>Internal:</b> this class is no API and can change in every release.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are stateless and can be called from any thread, as long as the tree is not changed meanwhile.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class JacksonTreeCopy {

    /**
     * Private constructor, this class has only static methods.
     */
    private JacksonTreeCopy() {
        // Static methods only
    }

    /**
     * Copies a tree of Jackson that lies below a known number of objects and arrays.
     *
     * @param shape the adapter's way to make and fill nodes; must not be {@code null}
     * @param value the tree; must not be {@code null}
     * @param depth the number of objects and arrays around the tree, such as 1 for a value that becomes an element or a
     *              field
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if objects and arrays are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, or if the shape refuses a value
     */
    @NotNull
    public static JsonNode copy(@NotNull final TreeCopy.Shape<JsonNode> shape,
                                @NotNull final JsonNode value,
                                final int depth) {
        Preconditions.checkNotNull(shape, "shape must not be null");
        Preconditions.checkNotNull(value, "value must not be null");
        if (!isContainer(value)) {
            return shape.leaf(value);
        }
        return copyNear(shape, value, depth, new Object[TreeCopy.RECURSION_LEVELS], 0);
    }

    /**
     * Copies an object or array with recursion while it lies fewer than {@link TreeCopy#RECURSION_LEVELS} levels below
     * the start of the copy.
     *
     * @param shape the adapter's way to make and fill nodes
     * @param value an object or array
     * @param depth the number of objects and arrays around the value
     * @param path  the objects and arrays around the value since the start of the copy
     * @param level the number of entries of {@code path} in use
     * @return the copy; never {@code null}
     * @throws IllegalArgumentException if objects and arrays are nested deeper than {@link Conversions#MAX_DEPTH}, if
     *                                  one of them contains itself, or if the shape refuses a value
     */
    @NotNull
    private static JsonNode copyNear(@NotNull final TreeCopy.Shape<JsonNode> shape,
                                     @NotNull final JsonNode value,
                                     final int depth,
                                     @NotNull final Object[] path,
                                     final int level) {
        if (level == TreeCopy.RECURSION_LEVELS || depth >= Conversions.MAX_DEPTH) {
            return TreeCopy.walkBelow(shape, value, depth, path, level);
        }
        path[level] = value;
        if (value instanceof ObjectNode object) {
            final JsonNode target = shape.newObject();
            final Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                final Map.Entry<String, JsonNode> field = fields.next();
                final JsonNode child = field.getValue();
                shape.put(target, field.getKey(), isContainer(child)
                        ? copyNear(shape, child, depth + 1, path, level + 1)
                        : shape.leaf(child));
            }
            return target;
        }
        final JsonNode target = shape.newArray(value);
        for (final JsonNode child : (ArrayNode) value) {
            shape.add(target, isContainer(child)
                    ? copyNear(shape, child, depth + 1, path, level + 1)
                    : shape.leaf(child));
        }
        return target;
    }

    /**
     * Tells whether a node is an object or an array, as the shapes of the adapters do.
     *
     * @param node the node
     * @return {@code true} for an {@link ObjectNode} or an {@link ArrayNode}
     */
    private static boolean isContainer(@NotNull final JsonNode node) {
        return node instanceof ObjectNode || node instanceof ArrayNode;
    }
}
