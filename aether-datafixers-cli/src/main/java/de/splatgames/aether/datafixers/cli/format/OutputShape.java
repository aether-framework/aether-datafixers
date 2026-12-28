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
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;

/**
 * Measures the nesting of a document before it is written.
 *
 * <p>A writer in block style or with indentation indents each line by its depth, so the output of deeply nested data
 * grows with the depth times the number of values, far beyond the size of the input. The format handlers write a
 * document that is nested deeper than {@link #MAX_INDENTED_DEPTH} levels without indentation instead.</p>
 *
 * @author Erik Pförtner
 * @since 0.5.1
 */
final class OutputShape {

    /**
     * The deepest nesting of lists and maps, the root counted as one, that is written with indentation: {@value}.
     */
    static final int MAX_INDENTED_DEPTH = 32;

    /**
     * Private constructor, this class has only static methods.
     */
    private OutputShape() {
        // Static methods only
    }

    /**
     * Tells whether a Jackson tree is nested deeper than {@link #MAX_INDENTED_DEPTH} levels.
     *
     * @param root the tree; must not be {@code null}
     * @return whether it is too deep for indentation
     */
    static boolean isDeep(@NotNull final JsonNode root) {
        if (!root.isContainerNode()) {
            return false;
        }
        final Deque<Iterator<JsonNode>> open = new ArrayDeque<>();
        open.push(root.elements());
        while (!open.isEmpty()) {
            final Iterator<JsonNode> children = open.peek();
            if (!children.hasNext()) {
                open.pop();
                continue;
            }
            final JsonNode child = children.next();
            if (child.isContainerNode()) {
                if (open.size() >= MAX_INDENTED_DEPTH) {
                    return true;
                }
                open.push(child.elements());
            }
        }
        return false;
    }

    /**
     * Tells whether a Gson tree is nested deeper than {@link #MAX_INDENTED_DEPTH} levels.
     *
     * @param root the tree; must not be {@code null}
     * @return whether it is too deep for indentation
     */
    static boolean isDeep(@NotNull final JsonElement root) {
        if (!root.isJsonObject() && !root.isJsonArray()) {
            return false;
        }
        final Deque<Iterator<JsonElement>> open = new ArrayDeque<>();
        open.push(children(root));
        while (!open.isEmpty()) {
            final Iterator<JsonElement> children = open.peek();
            if (!children.hasNext()) {
                open.pop();
                continue;
            }
            final JsonElement child = children.next();
            if (child.isJsonObject() || child.isJsonArray()) {
                if (open.size() >= MAX_INDENTED_DEPTH) {
                    return true;
                }
                open.push(children(child));
            }
        }
        return false;
    }

    /**
     * Returns the values of a Gson object or the elements of a Gson array.
     */
    @NotNull
    private static Iterator<JsonElement> children(@NotNull final JsonElement container) {
        if (container instanceof JsonArray array) {
            return array.iterator();
        }
        final Iterator<Map.Entry<String, JsonElement>> entries = ((JsonObject) container).entrySet().iterator();
        return new Iterator<>() {
            @Override
            public boolean hasNext() {
                return entries.hasNext();
            }

            @Override
            public JsonElement next() {
                return entries.next().getValue();
            }
        };
    }
}
