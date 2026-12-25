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

package de.splatgames.aether.datafixers.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.codec.Codec;
import de.splatgames.aether.datafixers.api.codec.Codecs;
import de.splatgames.aether.datafixers.api.codec.RecordCodecBuilder;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.DecodeException;
import de.splatgames.aether.datafixers.api.exception.EncodeException;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.type.SimpleType;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests that exceptions of a codec reach the caller of {@link AetherDataFixer} as library exceptions.
 */
@DisplayName("AetherDataFixer with codecs that throw")
class AetherDataFixerCodecExceptionTest {

    private static final DataVersion VERSION = new DataVersion(1);
    private static final TypeReference PLAYER = new TypeReference("player");

    record Player(String name) {
        static final Codec<Player> CODEC = RecordCodecBuilder.create(i ->
                i.group(Codecs.STRING.fieldOf("name").forGetter(Player::name)).apply(i, Player::new));

        Player {
            if (name.isEmpty()) {
                throw new IllegalArgumentException("name must not be empty");
            }
        }
    }

    private static AetherDataFixer fixer(final Codec<?> codec) {
        final SimpleTypeRegistry types = new SimpleTypeRegistry();
        types.register(new SimpleType<>(PLAYER, codec));
        final SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        schemas.register(new Schema(VERSION, types));
        return new AetherDataFixer(VERSION, schemas, new DataFixerBuilder(VERSION).build());
    }

    private static TaggedDynamic data(final String text) {
        final Dynamic<JsonElement> dynamic = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(text));
        return new TaggedDynamic(PLAYER, dynamic);
    }

    @Test
    @DisplayName("decode() throws DecodeException if the record constructor throws")
    void constructorException() {
        assertThatThrownBy(() -> fixer(Player.CODEC).decode(VERSION, data("{\"name\":\"\"}")))
                .isInstanceOf(DecodeException.class)
                .hasMessageContaining("name must not be empty")
                .satisfies(e -> assertThat(((DecodeException) e).getTypeReference()).isEqualTo(PLAYER));
        assertThatThrownBy(() -> fixer(Player.CODEC).decode(VERSION, data("{}")))
                .isInstanceOf(DecodeException.class)
                .hasMessageContaining("Missing field: name");
    }

    @Test
    @DisplayName("decode() keeps an exception of xmap as the cause")
    void xmapExceptionWhileDecoding() {
        final Codec<Integer> codec = Codecs.STRING.xmap(Integer::parseInt, Object::toString);

        assertThat(fixer(codec).<Integer>decode(VERSION, data("\"5\""))).isEqualTo(5);
        assertThatThrownBy(() -> fixer(codec).decode(VERSION, data("\"x\"")))
                .isInstanceOf(DecodeException.class)
                .hasCauseInstanceOf(NumberFormatException.class)
                .satisfies(e -> assertThat(((DecodeException) e).getTypeReference()).isEqualTo(PLAYER));
    }

    @Test
    @DisplayName("encode() keeps an exception of xmap as the cause")
    void xmapExceptionWhileEncoding() {
        final Codec<String> codec = Codecs.INT.xmap(Object::toString, Integer::parseInt);

        assertThatThrownBy(() -> fixer(codec).encode(VERSION, PLAYER, "x", GsonOps.INSTANCE))
                .isInstanceOf(EncodeException.class)
                .hasCauseInstanceOf(NumberFormatException.class)
                .satisfies(e -> {
                    assertThat(((EncodeException) e).getTypeReference()).isEqualTo(PLAYER);
                    assertThat(((EncodeException) e).getFailedValue()).isEqualTo("x");
                });
    }

    @Test
    @DisplayName("an Error is not caught")
    void errorsAreNotCaught() {
        final Codec<String> codec = Codecs.STRING.xmap(s -> {
            throw new AssertionError("boom");
        }, s -> {
            throw new AssertionError("boom");
        });

        assertThatThrownBy(() -> fixer(codec).decode(VERSION, data("\"x\""))).isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> fixer(codec).encode(VERSION, PLAYER, "x", GsonOps.INSTANCE))
                .isInstanceOf(AssertionError.class);
    }
}
