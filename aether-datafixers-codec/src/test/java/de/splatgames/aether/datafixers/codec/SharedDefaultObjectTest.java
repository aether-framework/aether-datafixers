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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Converts and copies data into which a migration wrote one default object many times, as {@code Rules.addField}
 * with an object as default does in Gson and Jackson: all entries then hold the same node. The parsers of these
 * libraries never share a node, so copies and conversions copy such a node once per place without a limit.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("A default object that a migration writes into many entries")
class SharedDefaultObjectTest {

    private static final int ENTRIES = 200_000;

    static Stream<Arguments> cases() {
        final List<Arguments> cases = new ArrayList<>();
        for (final Format source : Format.values()) {
            if (source == Format.SNAKE_YAML) {
                continue;
            }
            for (final int fields : new int[] {1, 2, 10}) {
                cases.add(Arguments.of(source, fields));
            }
        }
        return cases.stream();
    }

    /**
     * Returns a default object with the given number of fields.
     */
    private static Object position(final DynamicOps<Object> ops, final int fields) {
        return ops.createMap(IntStream.range(0, fields)
                .mapToObj(i -> Pair.of(ops.createString("f" + i), ops.createInt(i))));
    }

    @ParameterizedTest(name = "{0}, {1} fields")
    @MethodSource("cases")
    @DisplayName("that Rules.addField writes is kept by a second fix and converted to every format")
    void addField(final Format source, final int fields) {
        final DynamicOps<Object> ops = source.ops();
        final TypeRewriteRule add = Rules.addField(ops, "pos", new Dynamic<>(ops, position(ops, fields)));
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            final Object entry = ops.createMap(Stream.of(Pair.of(ops.createString("id"), ops.createInt(i))));
            final Typed<?> typed = add.apply(new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, entry)));
            entries.add(((Dynamic<?>) typed.value()).value());
        }

        checkSecondFixAndConversions(ops, entries, fields);
    }

    @ParameterizedTest(name = "{0}, {1} fields")
    @MethodSource("cases")
    @DisplayName("that a fix puts into every entry it builds is kept by a second fix and converted to every format")
    void builtIntoEveryEntry(final Format source, final int fields) {
        final DynamicOps<Object> ops = source.ops();
        final Object position = position(ops, fields);
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            // createMap holds the given values, so every entry holds the same default object
            entries.add(ops.createMap(Stream.of(Pair.of(ops.createString("id"), ops.createInt(i)),
                    Pair.of(ops.createString("pos"), position))));
        }

        checkSecondFixAndConversions(ops, entries, fields);
    }

    /**
     * Changes the root of the data, as a second fix does, and converts the result to every format.
     */
    private static void checkSecondFixAndConversions(final DynamicOps<Object> ops, final List<Object> entries,
                                                     final int fields) {
        final Object data = ops.createMap(Stream.of(Pair.of(ops.createString("entries"),
                ops.createList(entries.stream()))));

        // A second fix changes the root, which copies the data
        final Object fixed = ops.set(data, "format", ops.createInt(2));

        for (final Format target : Format.values()) {
            final Object converted = target.ops().convertTo(ops, fixed);
            final Dynamic<Object> last = new Dynamic<>(target.ops(), converted).get("entries").asListStream()
                    .result().orElseThrow().skip(ENTRIES - 1).findFirst().orElseThrow();
            assertThat(last.get("pos").get("f" + (fields - 1)).asNumber().result()).as(target.name())
                    .hasValueSatisfying(n -> assertThat(n.intValue()).isEqualTo(fields - 1));
        }
    }
}
