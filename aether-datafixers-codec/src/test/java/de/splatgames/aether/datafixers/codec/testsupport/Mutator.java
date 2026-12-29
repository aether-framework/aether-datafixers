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

package de.splatgames.aether.datafixers.codec.testsupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Changes a tree of a format in place, from outside the adapter, to prove that two trees share no changeable part.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
public final class Mutator {

    /** The key that {@link #mutate} adds to every map. */
    @NotNull
    public static final String MARK = "\u0000mutated";

    private Mutator() {
        // Static methods only
    }

    /**
     * Adds the entry {@link #MARK} to every map and appends text to every list, at every depth.
     *
     * @param format the format of the tree
     * @param tree   the tree
     */
    @SuppressWarnings("unchecked")
    public static void mutate(@NotNull final Format format, @NotNull final Object tree) {
        if (tree instanceof JsonObject object) {
            final List<JsonElement> children = new ArrayList<>(object.asMap().values());
            object.addProperty(MARK, true);
            children.forEach(child -> mutate(format, child));
        } else if (tree instanceof JsonArray array) {
            final List<JsonElement> children = new ArrayList<>(array.asList());
            array.add(MARK);
            children.forEach(child -> mutate(format, child));
        } else if (tree instanceof ObjectNode object) {
            final List<JsonNode> children = new ArrayList<>(object.properties().stream().map(Map.Entry::getValue)
                    .toList());
            object.put(MARK, true);
            children.forEach(child -> mutate(format, child));
        } else if (tree instanceof ArrayNode array) {
            final List<JsonNode> children = new ArrayList<>(array.valueStream().toList());
            array.add(MARK);
            children.forEach(child -> mutate(format, child));
        } else if (tree instanceof Map<?, ?> map) {
            final List<Object> children = new ArrayList<>(map.values());
            ((Map<String, Object>) map).put(MARK, Boolean.TRUE);
            children.forEach(child -> mutate(format, child));
        } else if (tree instanceof Collection<?> collection) {
            final List<Object> children = new ArrayList<>(collection);
            ((Collection<Object>) collection).add(MARK);
            children.forEach(child -> mutate(format, child));
        }
    }
}
