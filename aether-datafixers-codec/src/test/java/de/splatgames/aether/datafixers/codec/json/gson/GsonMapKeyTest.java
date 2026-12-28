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



package de.splatgames.aether.datafixers.codec.json.gson;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks keys of {@link GsonOps#createMap(Stream)} that Gson cannot write as text.
 */
@DisplayName("GsonOps.createMap with keys that are no texts")
class GsonMapKeyTest {

    private static JsonElement mapWithKey(final JsonElement key) {
        return GsonOps.INSTANCE.createMap(Stream.of(Pair.of(key, new JsonPrimitive(1))));
    }

    @Test
    @DisplayName("an object, null or an array of other than one element ends in an IllegalArgumentException")
    void unwritableKeys() {
        final JsonArray two = new JsonArray();
        two.add(1);
        two.add(2);
        for (final JsonElement key : List.of(new JsonObject(), JsonNull.INSTANCE, two, new JsonArray())) {
            assertThatThrownBy(() -> mapWithKey(key)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("A key of a map cannot be written as text: ");
        }
    }

    @Test
    @DisplayName("numbers, booleans and an array of one element are written as before")
    void writableKeys() {
        final JsonArray one = new JsonArray();
        one.add("k");

        assertThat(mapWithKey(new JsonPrimitive(7)).getAsJsonObject().has("7")).isTrue();
        assertThat(mapWithKey(new JsonPrimitive(true)).getAsJsonObject().has("true")).isTrue();
        assertThat(mapWithKey(one).getAsJsonObject().has("k")).isTrue();
    }

    @Test
    @DisplayName("a list as a key of SnakeYAML data ends in an IllegalArgumentException when converted to Gson")
    void listKeyFromSnakeYaml() {
        final Map<Object, Object> data = new LinkedHashMap<>();
        data.put(List.of(1, 2), "v");

        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, SnakeYamlOps.wrap(data)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
