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


package de.splatgames.aether.datafixers.codec.dynamic;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Checks what {@link Dynamic#convert(DynamicOps)} returns for the ops that the Dynamic already has, and for others.
 */
@DisplayName("Dynamic.convert")
class DynamicConvertTest {

    private static Dynamic<Object> settings(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        return new Dynamic<>(ops, ops.createMap(Stream.of(
                Pair.of(ops.createString("theme"), ops.createString("dark")),
                Pair.of(ops.createString("sizes"), ops.createList(Stream.of(ops.createInt(1), ops.createInt(2)))))));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("to its own ops returns a copy that shares no map or list with the original")
    void convertToOwnOps(final Format format) {
        final Dynamic<Object> data = settings(format);
        final Dynamic<Object> converted = data.convert(format.ops());

        assertAll(
                () -> assertThat(converted).isNotSameAs(data),
                () -> assertThat(converted.value()).isNotSameAs(data.value()),
                () -> assertThat(converted.get("sizes").value()).isNotSameAs(data.get("sizes").value()),
                () -> assertThat(converted.get("theme").asString().result()).contains("dark"),
                () -> assertThat(converted.get("sizes").asListStream().result().orElseThrow().count()).isEqualTo(2));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("to other ops still converts every value")
    void convertToOtherOps(final Format format) {
        final Format other = format == Format.GSON ? Format.SNAKE_YAML : Format.GSON;
        final Dynamic<Object> converted = settings(format).convert(other.ops());

        assertAll(
                () -> assertThat(converted.ops()).isSameAs(other.ops()),
                () -> assertThat(converted.get("theme").asString().result()).contains("dark"),
                () -> assertThat(converted.get("sizes").asListStream().result().orElseThrow().count()).isEqualTo(2));
    }
}
