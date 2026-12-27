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
package de.splatgames.aether.datafixers.core.fix;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks what results share with their input, as the JavaDoc of {@code Type.write} and {@code DataFixer.update}
 * describes: values that nothing changed are the same objects, and the input stays as it was.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Values shared between input and result")
class SharedValuesTest {

    private static final TypeReference PLAYER = new TypeReference("player");

    @Test
    @DisplayName("an update holds the values of unchanged fields and leaves the input as it was")
    void update() {
        final DataFix<JsonElement> rename = new DataFix<>() {
            @Override
            public @NotNull String name() {
                return "rename";
            }

            @Override
            public @NotNull DataVersion fromVersion() {
                return new DataVersion(1);
            }

            @Override
            public @NotNull DataVersion toVersion() {
                return new DataVersion(2);
            }

            @Override
            public @NotNull Dynamic<JsonElement> apply(@NotNull final TypeReference type,
                                                       @NotNull final Dynamic<JsonElement> input,
                                                       @NotNull final DataFixerContext context) {
                final Dynamic<JsonElement> name = input.get("playerName");
                return name == null ? input : input.remove("playerName").set("name", name);
            }
        };
        final DataFixer fixer = new DataFixerBuilder(new DataVersion(2)).addFix(PLAYER, rename).build();
        final JsonObject input = new JsonObject();
        input.addProperty("playerName", "Alice");
        final JsonObject position = new JsonObject();
        position.addProperty("x", 1);
        input.add("position", position);

        final JsonElement result = fixer.update(PLAYER, new Dynamic<>(GsonOps.INSTANCE, (JsonElement) input),
                new DataVersion(1), new DataVersion(2)).value();

        assertThat(result.getAsJsonObject().get("position")).isSameAs(position);
        assertThat(result.getAsJsonObject().has("playerName")).isFalse();
        assertThat(input.has("playerName")).isTrue();
        assertThat(input.has("name")).isFalse();
    }

    @Test
    @DisplayName("writing the remainder of a type gives the tree that was read")
    void remainder() {
        @SuppressWarnings("unchecked")
        final Type<Object> type = (Type<Object>) DSL.remainder().apply(TypeFamily.empty());
        final JsonObject input = new JsonObject();
        input.add("inner", new JsonObject());

        final Object value = type.read(new Dynamic<>(GsonOps.INSTANCE, (JsonElement) input))
                .getOrThrow(IllegalStateException::new);
        final JsonElement written = type.write(value, GsonOps.INSTANCE).getOrThrow(IllegalStateException::new).value();

        assertThat(written).isSameAs(input);
    }
}
