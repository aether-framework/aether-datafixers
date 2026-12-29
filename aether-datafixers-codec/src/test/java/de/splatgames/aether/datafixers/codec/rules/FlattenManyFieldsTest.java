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

package de.splatgames.aether.datafixers.codec.rules;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Flattens a nested map with many fields, which the data and not the rule decides.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("flattenField with many fields")
class FlattenManyFieldsTest {

    private static final int FIELDS = 50_000;

    static Stream<Arguments> allOps() {
        return Stream.of(Arguments.of("Gson", GsonOps.INSTANCE), Arguments.of("Jackson", JacksonJsonOps.INSTANCE),
                Arguments.of("SnakeYAML", SnakeYamlOps.INSTANCE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allOps")
    @DisplayName("moves 50,000 fields to the outer map in one pass, and a field of the nested map replaces an outer one")
    <T> void manyFields(final String name, final DynamicOps<T> ops) {
        final T nested = ops.createMap(IntStream.range(0, FIELDS)
                .mapToObj(i -> Pair.of(ops.createString("k" + i), ops.createInt(i))));
        final T outer = ops.set(ops.set(ops.set(ops.emptyMap(), "first", ops.createInt(-1)), "k7",
                ops.createInt(-7)), "meta", nested);

        // Before, each field copied the whole outer map once: minutes for this count
        final Typed<?> flattened = assertTimeoutPreemptively(Duration.ofSeconds(20), () ->
                Rules.flattenField(ops, "meta").apply(new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, outer))));

        @SuppressWarnings("unchecked") final Dynamic<T> result = (Dynamic<T>) flattened.value();
        assertThat(result.get("meta")).isNull();
        assertThat(result.get("first").asInt().result()).contains(-1);
        assertThat(result.get("k7").asInt().result()).contains(7);
        assertThat(result.get("k" + (FIELDS - 1)).asInt().result()).contains(FIELDS - 1);
        assertThat(result.asMapStream().result().orElseThrow().count()).isEqualTo(FIELDS + 1);
    }
}
