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
import com.fasterxml.jackson.databind.node.POJONode;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the Java value inside a Jackson node that is no object or array, for the limits of {@link Repeats}.
 *
 * <p><b>Internal:</b> this class is no API and can change in every release. Only the Jackson adapters load it.</p>
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@ApiStatus.Internal
public final class JacksonScalars {

    private JacksonScalars() {
        // Static methods only
    }

    /**
     * Returns the value inside a node without copying it.
     *
     * @param node the node; must not be {@code null}
     * @return the text of a text node, the bytes of a binary node, the number of a number node, the object of a POJO
     *         node, or {@code null} for a boolean, a null and a missing node
     */
    @Nullable
    public static Object scalar(@NotNull final JsonNode node) {
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBinary()) {
            return binary(node);
        }
        if (node instanceof POJONode pojo) {
            return pojo.getPojo();
        }
        return null;
    }

    /**
     * Returns the bytes of a binary node.
     */
    @Nullable
    private static byte[] binary(@NotNull final JsonNode node) {
        try {
            return node.binaryValue();
        } catch (final java.io.IOException e) {
            return null;
        }
    }
}
