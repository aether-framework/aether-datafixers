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



package de.splatgames.aether.datafixers.codec;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that a tagged choice names an unknown tag by its length, not by its content.
 */
@DisplayName("Messages of a tagged choice")
class TaggedChoiceMessagesTest {

    @Test
    @DisplayName("an unknown tag from the data is named by its length")
    void unknownTag() {
        final Type<?> type = Type.taggedChoice("kind", Map.of("a", Type.PASSTHROUGH));
        final String tag = "SECRET-TAG-" + "x".repeat(100_000);

        final var result = type.read(new Dynamic<>(GsonOps.INSTANCE,
                JsonParser.parseString("{\"kind\":\"" + tag + "\"}")));

        assertThat(result.error()).hasValueSatisfying(message -> assertThat(message)
                .contains("Unknown tag value: a text of " + tag.length() + " characters")
                .doesNotContain("SECRET"));
    }
}
