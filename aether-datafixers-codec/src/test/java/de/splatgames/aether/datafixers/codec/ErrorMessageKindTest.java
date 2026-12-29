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

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.api.util.Pair;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks that the error messages of all six {@link DynamicOps} name the kind of a value and leave out its content.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Error messages of the formats")
class ErrorMessageKindTest {

    private static final String CONTENT = "content-of-the-value";

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("name the kind of a map or list and none of the values in it")
    void mapAndListByKind(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object text = ops.createString(CONTENT);
        final Object map = ops.createMap(Stream.of(
                Pair.of(ops.createString("field"), text)));
        final Object list = ops.createList(Stream.of(text));
        final String mapKind = format == Format.SNAKE_YAML ? "map" : "object";
        final String listKind = format == Format.SNAKE_YAML ? "list" : "array";

        final List<DataResult<?>> aboutMap = List.of(ops.getBooleanValue(map), ops.getNumberValue(map),
                ops.getStringValue(map), ops.getList(map), ops.mergeToList(map, text));
        final List<DataResult<?>> aboutList = List.of(ops.getBooleanValue(list), ops.getNumberValue(list),
                ops.getStringValue(list), ops.getMapEntries(list), ops.mergeToMap(list, text, text),
                ops.mergeToMap(list, map), ops.mergeToMap(map, list));

        assertThat(aboutMap).allSatisfy(result -> assertThat(result.error().orElseThrow())
                .endsWith(": " + mapKind).doesNotContain(CONTENT).doesNotContain("field"));
        assertThat(aboutList).allSatisfy(result -> assertThat(result.error().orElseThrow())
                .endsWith(": " + listKind).doesNotContain(CONTENT));
        assertThat(ops.mergeToMap(map, list, text).error().orElseThrow())
                .isEqualTo("Key is not a string: " + listKind);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Format.class)
    @DisplayName("name the kind of a text, a number and a boolean instead of their content")
    void scalarsByKind(final Format format) {
        final DynamicOps<Object> ops = format.ops();
        final Object text = ops.createString(CONTENT);
        final Object number = ops.createInt(12345);
        final Object yes = ops.createBoolean(true);

        assertThat(ops.getNumberValue(text).error().orElseThrow()).endsWith(": string").doesNotContain(CONTENT);
        assertThat(ops.getBooleanValue(text).error().orElseThrow()).endsWith(": string").doesNotContain(CONTENT);
        assertThat(ops.getStringValue(number).error().orElseThrow()).endsWith(": number").doesNotContain("12345");
        assertThat(ops.getList(yes).error().orElseThrow()).endsWith(": boolean");
    }
}
