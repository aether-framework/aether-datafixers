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

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reads numbers of Gson that cannot be converted to a type of Java, such as {@code 1e10000}, whose lazily parsed
 * number throws an exception with its text when it is converted.
 */
@DisplayName("Numbers of Gson that cannot be converted")
class GsonUnconvertibleNumberTest {

    private static final JsonElement NUMBER = JsonParser.parseString("1e10000");

    private static void assertError(final DataResult<?> result, final String target) {
        assertThat(result.isError()).isTrue();
        assertThat(result.error()).hasValue("Number cannot be converted to " + target);
    }

    @Test
    @DisplayName("the number codecs return an error without the text of the number")
    void codecs() {
        final List<Codec<?>> codecs = List.of(Codecs.INT, Codecs.LONG, Codecs.SHORT, Codecs.BYTE);
        final List<String> targets = List.of("int", "long", "short", "byte");
        for (int i = 0; i < codecs.size(); i++) {
            assertError(codecs.get(i).decode(GsonOps.INSTANCE, NUMBER), targets.get(i));
        }
    }

    @Test
    @DisplayName("the number getters of Dynamic return an error without the text of the number")
    void dynamic() {
        final Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, NUMBER);

        assertError(dynamic.asInt(), "int");
        assertError(dynamic.asLong(), "long");
        assertError(dynamic.asShort(), "short");
        assertError(dynamic.asByte(), "byte");
    }

    @Test
    @DisplayName("a number that can be converted is read as before")
    void ordinaryNumber() {
        final Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("42"));

        assertThat(dynamic.asInt().result()).contains(42);
        assertThat(Codecs.LONG.decode(GsonOps.INSTANCE, JsonParser.parseString("42")).result().orElseThrow().first())
                .isEqualTo(42L);
    }
}
