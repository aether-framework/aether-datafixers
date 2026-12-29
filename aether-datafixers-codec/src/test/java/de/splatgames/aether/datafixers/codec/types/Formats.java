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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.params.provider.Arguments;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Reads the same JSON text with several formats, so that a test can run once per format.
 */
final class Formats {

    private Formats() {
    }

    /**
     * Returns one argument per format: a function that parses JSON text to a {@link Dynamic} of that format.
     *
     * @return the formats, never {@code null}
     */
    static Stream<Arguments> all() {
        return Stream.of(
                Arguments.of("GsonOps", (Function<String, Dynamic<?>>) Formats::gson),
                Arguments.of("JacksonJsonOps", (Function<String, Dynamic<?>>) Formats::jackson),
                Arguments.of("SnakeYamlOps", (Function<String, Dynamic<?>>) Formats::snakeYaml)
        );
    }

    static Dynamic<?> gson(final String text) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(text));
    }

    static Dynamic<?> jackson(final String text) {
        try {
            return new Dynamic<>(JacksonJsonOps.INSTANCE, new ObjectMapper().readTree(text));
        } catch (final JsonProcessingException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    static Dynamic<?> snakeYaml(final String text) {
        return new Dynamic<>(SnakeYamlOps.INSTANCE, toSnakeYaml(JsonParser.parseString(text)));
    }

    private static Object toSnakeYaml(final JsonElement element) {
        if (element.isJsonObject()) {
            final Map<String, Object> map = new LinkedHashMap<>();
            element.getAsJsonObject().entrySet().forEach(e -> map.put(e.getKey(), toSnakeYaml(e.getValue())));
            return map;
        }
        if (element.isJsonArray()) {
            final List<Object> list = new ArrayList<>();
            element.getAsJsonArray().forEach(e -> list.add(toSnakeYaml(e)));
            return list;
        }
        if (element.isJsonNull()) {
            return SnakeYamlOps.INSTANCE.empty();
        }
        final JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            return primitive.getAsBoolean();
        }
        return primitive.isNumber() ? number(primitive.getAsString()) : primitive.getAsString();
    }

    private static Number number(final String text) {
        if (text.matches(".*[.eE].*")) {
            return Double.valueOf(text);
        }
        final BigInteger value = new BigInteger(text);
        if (value.bitLength() < 32) {
            return value.intValue();
        }
        return value.bitLength() < 64 ? (Number) value.longValue() : value;
    }
}
