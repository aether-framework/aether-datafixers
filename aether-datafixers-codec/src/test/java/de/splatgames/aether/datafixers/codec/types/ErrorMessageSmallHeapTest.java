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
package de.splatgames.aether.datafixers.codec.types;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Reads data that a type refuses at every level, so that the error message describes many levels. The build runs this
 * class with a small heap, in which the message must stay small.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Error messages of types on deeply nested data in a small heap")
class ErrorMessageSmallHeapTest {

    private static final long MAX_HEAP = 300L * 1024 * 1024;

    @BeforeAll
    static void smallHeap() {
        assumeTrue(Boolean.getBoolean("aether.test.smallHeap"), "runs in the execution small-heap of the build");
        assertThat(Runtime.getRuntime().maxMemory())
                .as("the build runs this class with a small heap, see the pom of the module")
                .isLessThanOrEqualTo(MAX_HEAP);
    }

    @Test
    @DisplayName("a message about nested lists names the kind of the value and not its content")
    void nestedListsAroundLongText() {
        final Type<?> type = DSL.recursive("n", self -> DSL.or(DSL.list(self), DSL.field("v", DSL.string())))
                .apply(TypeFamily.empty());
        JsonElement value = new JsonPrimitive("x".repeat(400_000));
        for (int i = 0; i < 250; i++) {
            final JsonArray array = new JsonArray();
            array.add(value);
            value = array;
        }

        final DataResult<?> result = type.read(new Dynamic<>(GsonOps.INSTANCE, value));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message)
                .contains("Expected an object, but found: a list").doesNotContain("xxxxxxxxxx"));
    }

    @Test
    @DisplayName("a message of two recursive alternatives that both fail at every level stays short")
    void twoRecursiveAlternatives() {
        final Type<?> type = DSL.recursive("n", self -> DSL.or(
                DSL.and(DSL.optionalField("next", self), DSL.field("a", DSL.intType())),
                DSL.and(DSL.optionalField("next", self), DSL.field("b", DSL.intType())))).apply(TypeFamily.empty());
        JsonObject value = new JsonObject();
        value.addProperty("c", 1);
        for (int i = 0; i < 22; i++) {
            final JsonObject parent = new JsonObject();
            parent.add("next", value);
            parent.addProperty("c", 1);
            value = parent;
        }

        final DataResult<?> result = type.read(new Dynamic<>(GsonOps.INSTANCE, value));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message)
                .startsWith("Neither left nor right codec matched: ")
                .hasSizeLessThan(3 * Codecs.MAX_NESTED_MESSAGE_LENGTH));
    }
}
