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
package de.splatgames.aether.datafixers.api.codec;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.TestOps;
import de.splatgames.aether.datafixers.api.type.Type;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Error messages of codecs and types name the kind of a value and the limits of the schema, never the value that
 * came from the data: a message can reach a log.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Messages without values of the data")
class MessagesWithoutDataTest {

    @Test
    @DisplayName("an unknown tag is named by its length, with the tags of the schema")
    void unknownTag() {
        final Map<String, Type<?>> choices = new LinkedHashMap<>();
        choices.put("player", Type.field("name", Type.STRING));
        choices.put("monster", Type.field("hostile", Type.BOOL));
        final Type<?> type = Type.taggedChoice("type", choices);
        final String tag = "SECRET-TAG-" + "x".repeat(5_000_000);

        final String message = type.read(new Dynamic<>(TestOps.INSTANCE, Map.of("type", tag))).error().orElseThrow();

        assertThat(message).doesNotContain("SECRET")
                .contains("Unknown tag value: a text of " + tag.length()
                        + " characters, expected one of: monster, player")
                .hasSizeLessThan(200);
    }

    @Test
    @DisplayName("a number out of range for its codec is named by the range, not by its digits")
    void numbers() {
        final String tooLarge = Codecs.INT.parse(TestOps.INSTANCE, new BigInteger("98765432109876543210"))
                .error().orElseThrow();
        final String fraction = Codecs.INT.parse(TestOps.INSTANCE, 4711.5).error().orElseThrow();
        final String range = Codecs.intRange(0, 10).parse(TestOps.INSTANCE, 4711).error().orElseThrow();

        assertThat(tooLarge).isEqualTo("Number is out of range for int");
        assertThat(fraction).isEqualTo("Number has a fraction and is not a valid int");
        assertThat(range).isEqualTo("Value outside of range [0, 10]");
    }
}
