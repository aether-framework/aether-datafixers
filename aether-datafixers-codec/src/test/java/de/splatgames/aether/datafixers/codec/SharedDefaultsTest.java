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
 * Migrates trees of Gson and Jackson in which a fix has set one default object in very many entries, as
 * {@link Rules#addField} does. Such a tree holds the same object in each entry; later copies and conversions copy it
 * at each place, as before.
 */
@DisplayName("Trees with one default object in many entries")
class SharedDefaultsTest {

    private static final int ENTRIES = 200_000;

    static Stream<Arguments> cases() {
        final List<Arguments> cases = new ArrayList<>();
        for (final Format format : List.of(Format.GSON, Format.JACKSON_JSON, Format.JACKSON_YAML, Format.JACKSON_TOML,
                Format.JACKSON_XML, Format.LEGACY_GSON, Format.LEGACY_JACKSON)) {
            for (final int fields : new int[]{1, 2, 10}) {
                cases.add(Arguments.of(format, fields));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}, default with {1} fields")
    @MethodSource("cases")
    @DisplayName("addField with a map default, a second fix on the root, conversions and set on the root")
    void sharedDefault(final Format format, final int fields) {
        final DynamicOps<Object> ops = format.ops();
        final Object defaultValue = ops.createMap(IntStream.range(0, fields)
                .mapToObj(i -> Pair.of(ops.createString("f" + i), ops.createInt(0))));
        final TypeRewriteRule addField = Rules.addField(ops, "pos", new Dynamic<>(ops, defaultValue));
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            final Object entry = ops.createMap(Stream.of(Pair.of(ops.createString("id"), ops.createInt(i))));
            final Typed<Dynamic<?>> typed = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, entry));
            entries.add(((Dynamic<?>) addField.rewrite(typed.type(), typed).orElseThrow().value()).value());
        }
        final Object root = ops.createMap(Stream.of(Pair.of(ops.createString("entries"), ops.createList(entries.stream()))));

        // A second fix that changes the root copies the whole tree
        final Dynamic<Object> second = new Dynamic<>(ops, root).set("format", new Dynamic<>(ops, ops.createString("v2")));
        assertThat(second.get("entries").asListStream().result().orElseThrow().count()).isEqualTo(ENTRIES);

        for (final Format target : Format.values()) {
            final Object converted = target.ops().convertTo(ops, second.value());
            final Dynamic<Object> last = new Dynamic<>(target.ops(), converted).get("entries")
                    .asListStream().result().orElseThrow().skip(ENTRIES - 1).findFirst().orElseThrow();
            assertThat(last.get("pos").asMapStream().result().orElseThrow().count()).as("%s", target)
                    .isEqualTo(fields);
        }
        assertThat(ops.get(ops.set(second.value(), "format", ops.createString("v3")), "format")).isNotNull();
        assertThat(ops.mergeToMap(second.value(), ops.createString("k"), ops.createInt(1)).result()).isPresent();
    }
}
