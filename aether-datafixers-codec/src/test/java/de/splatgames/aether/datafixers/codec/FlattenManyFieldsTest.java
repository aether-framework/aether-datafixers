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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Flattens a nested object with very many fields. The rule merges the fields into the root once; copying the root
 * once for each field took minutes for this many fields.
 */
@DisplayName("Rules.flattenField with many fields")
class FlattenManyFieldsTest {

    private static final int FIELDS = 50_000;

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Format.class, names = {"GSON", "JACKSON_JSON", "SNAKE_YAML"})
    @DisplayName("moves every field to the root, in order, in a time that grows with the number of fields")
    void manyFields(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object meta = ops.createMap(IntStream.range(0, FIELDS)
                .mapToObj(i -> Pair.of(ops.createString("f" + i), ops.createInt(i))));
        final Object data = ops.createMap(Stream.of(
                Pair.of(ops.createString("name"), ops.createString("n")),
                Pair.of(ops.createString("f0"), ops.createInt(-1)),
                Pair.of(ops.createString("meta"), meta)));
        final TypeRewriteRule rule = Rules.flattenField(ops, "meta");
        final Typed<Dynamic<?>> input = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, data));

        final Dynamic<?> result = assertTimeoutPreemptively(Duration.ofSeconds(30),
                () -> (Dynamic<?>) rule.rewrite(input.type(), input).orElseThrow().value());

        final List<String> keys = result.asMapStream().result().orElseThrow()
                .map(entry -> entry.first().asString().result().orElseThrow()).toList();
        assertThat(keys).hasSize(FIELDS + 1).startsWith("name", "f0", "f1").endsWith("f" + (FIELDS - 1))
                .doesNotContain("meta");
        assertThat(result.get("f0").asInt().result()).contains(0);
        assertThat(result.get("f" + (FIELDS - 1)).asInt().result()).contains(FIELDS - 1);
    }
}
