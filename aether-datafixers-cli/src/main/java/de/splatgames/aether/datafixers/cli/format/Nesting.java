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
package de.splatgames.aether.datafixers.cli.format;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonElement;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Tells whether data is nested deeper than a number of levels, so that a handler can write deep data without
 * indentation.
 *
 * <p>An indented writer starts each value in depth {@code d} with about {@code 2·d} spaces, so its text grows with the
 * number of values times the depth, while the input needs only a pair of brackets per level. Above
 * {@link FormatHandler#MAX_INDENTED_DEPTH} levels the handlers therefore write the compact form.</p>
 *
 * <p>The walk keeps its own stack of at most {@code levels} entries and stops as soon as it is deeper than
 * {@code levels}. A container that occurs in several places is walked again only when it is met in a deeper level
 * than before, so shallow data costs at most {@code levels} walks of each container, also when its lists and maps are
 * shared.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
final class Nesting {

    /**
     * Private constructor, this class has only static methods.
     */
    private Nesting() {
        // Static methods only
    }

    /**
     * Tells whether a tree of Gson has more than the given number of levels of arrays and objects.
     *
     * @param data   the tree
     * @param levels the number of levels
     * @return {@code true} if an array or object lies in a level beyond {@code levels}
     */
    static boolean deeperThan(@NotNull final JsonElement data, final int levels) {
        return deeperThan(data, levels, node -> {
            if (node instanceof JsonElement element && element.isJsonObject()) {
                return element.getAsJsonObject().asMap().values().iterator();
            }
            if (node instanceof JsonElement element && element.isJsonArray()) {
                return element.getAsJsonArray().iterator();
            }
            return null;
        });
    }

    /**
     * Tells whether a tree of Jackson has more than the given number of levels of arrays and objects.
     *
     * @param data   the tree
     * @param levels the number of levels
     * @return {@code true} if an array or object lies in a level beyond {@code levels}
     */
    static boolean deeperThan(@NotNull final JsonNode data, final int levels) {
        return deeperThan(data, levels, node -> node instanceof JsonNode tree && tree.isContainerNode()
                ? tree.elements() : null);
    }

    /**
     * Tells whether data of SnakeYAML has more than the given number of levels of lists, sets and maps. The keys of a
     * map count as its values.
     *
     * @param data   the data
     * @param levels the number of levels
     * @return {@code true} if a list, set or map lies in a level beyond {@code levels}
     */
    static boolean deeperThanCollections(@NotNull final Object data, final int levels) {
        return deeperThan(data, levels, node -> {
            if (node instanceof Map<?, ?> map) {
                return map.entrySet().stream()
                        .<Object>mapMulti((entry, next) -> {
                            next.accept(entry.getKey());
                            next.accept(entry.getValue());
                        })
                        .iterator();
            }
            if (node instanceof Iterable<?> iterable) {
                return iterable.iterator();
            }
            return null;
        });
    }

    /**
     * Walks the containers of data up to one level beyond {@code levels}.
     *
     * @param data     the data
     * @param levels   the number of levels
     * @param children the children of a container, or {@code null} for a value that is no container
     * @return {@code true} if a container lies in a level beyond {@code levels}
     */
    private static boolean deeperThan(@NotNull final Object data, final int levels,
                                      @NotNull final Children children) {
        final Iterator<?> top = children.of(data);
        if (top == null) {
            return false;
        }
        if (levels < 1) {
            return true;
        }
        // The deepest level at which each container was walked: a container that occurs in several places is walked
        // again only from a deeper place, so a graph of shared containers costs at most levels walks per container
        final Map<Object, Integer> walkedAt = new IdentityHashMap<>();
        walkedAt.put(data, 1);
        final Deque<Iterator<?>> open = new ArrayDeque<>();
        open.push(top);
        while (!open.isEmpty()) {
            final Iterator<?> current = open.peek();
            if (!current.hasNext()) {
                open.pop();
                continue;
            }
            final Object next = current.next();
            final Iterator<?> inner = next == null ? null : children.of(next);
            if (inner != null) {
                if (open.size() == levels) {
                    return true;
                }
                final int level = open.size() + 1;
                final Integer before = walkedAt.get(next);
                if (before == null || before < level) {
                    walkedAt.put(next, level);
                    open.push(inner);
                }
            }
        }
        return false;
    }

    /**
     * The children of a container.
     */
    @FunctionalInterface
    private interface Children {

        /**
         * Returns the children of a value.
         *
         * @param value the value
         * @return the children, or {@code null} if the value is no container
         */
        @Nullable
        Iterator<?> of(@NotNull final Object value);
    }
}
