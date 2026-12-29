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
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.testsupport.Format;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Converts and copies data into which a migration wrote one value many times, as {@code Rules.addField} with a
 * default value or a fix that sets the same text in every entry does. All places then hold the same object. A copy
 * or conversion makes such a value once and shares it, so the data is accepted however often the value occurs.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Values that a migration writes into many places")
class SharedValuesTest {

    /** A text long enough that the walks remember it; its places together have more than 10,000,000 characters. */
    private static final String TEXT = "No description was given for this entry in the old format of the file, "
            + "so it stays empty.";

    /** The number of entries. */
    private static final int ENTRIES = 10_000_000 / TEXT.length() + 1_000;

    static Stream<Arguments> pairs() {
        final List<Arguments> pairs = new ArrayList<>();
        for (final Format source : Format.values()) {
            for (final Format target : Format.values()) {
                pairs.add(Arguments.of(source, target));
            }
        }
        return pairs.stream();
    }

    @ParameterizedTest(name = "{0} to {1}")
    @MethodSource("pairs")
    @DisplayName("a default value that Rules.addField writes into every entry is converted to every format")
    void defaultValue(final Format source, final Format target) {
        final DynamicOps<Object> ops = source.ops();
        final TypeRewriteRule add = Rules.addField(ops, "desc", new Dynamic<>(ops, ops.createString(TEXT)));
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            final Object entry = ops.createMap(Stream.of(Pair.of(ops.createString("id"), ops.createInt(i))));
            final Typed<?> typed = add.apply(new Typed<>(Type.PASSTHROUGH, new Dynamic<>(ops, entry)));
            entries.add(((Dynamic<?>) typed.value()).value());
        }
        final Object data = ops.createMap(Stream.of(Pair.of(ops.createString("entries"),
                ops.createList(entries.stream()))));

        final Object converted = target.ops().convertTo(ops, data);

        final List<Dynamic<Object>> result = new Dynamic<>(target.ops(), converted).get("entries").asListStream()
                .result().orElseThrow().toList();
        assertThat(result).hasSize(ENTRIES);
        assertThat(result.get(ENTRIES - 1).get("desc").asString().result()).contains(TEXT);
    }

    @Test
    @DisplayName("SnakeYAML: a text that a fix sets in every entry is copied, wrapped and converted")
    void textSetInEveryEntry() {
        final SnakeYamlOps ops = SnakeYamlOps.INSTANCE;
        final List<Object> entries = new ArrayList<>(ENTRIES);
        for (int i = 0; i < ENTRIES; i++) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("status", i);
            entries.add(entry);
        }
        final Dynamic<Object> data = new Dynamic<>(ops, (Object) Map.of("entries", entries));

        final Dynamic<Object> fixed = data.update("entries", list -> list.createList(list.asListStream()
                .result().orElseThrow().map(entry -> entry.set("status", entry.createString(TEXT)))));

        assertThat(SnakeYamlOps.wrap(fixed.value())).isNotNull();
        assertThat(ops.convertTo(ops, fixed.value())).isNotNull();
        assertThat(GsonOps.INSTANCE.convertTo(ops, fixed.value()).toString()).contains(TEXT);
    }

    @Test
    @DisplayName("SnakeYAML: a tree built in Java with the same long keys in many maps is wrapped and converted")
    void sameKeysInManyMaps() {
        final List<String> keys = new ArrayList<>();
        for (int k = 0; k < 10; k++) {
            keys.add(k + "_" + "k".repeat(70));
        }
        final int maps = 10_000_000 / (10 * 72) + 1_000;
        final List<Object> data = new ArrayList<>(maps);
        for (int i = 0; i < maps; i++) {
            final Map<String, Object> map = new LinkedHashMap<>();
            for (final String key : keys) {
                map.put(key, i);
            }
            data.add(map);
        }

        assertThat((List<?>) SnakeYamlOps.wrap(data)).hasSize(maps);
        assertThat(GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, data).getAsJsonArray()).hasSize(maps);
        assertThat(JacksonJsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, data)).hasSize(maps);
    }
}
