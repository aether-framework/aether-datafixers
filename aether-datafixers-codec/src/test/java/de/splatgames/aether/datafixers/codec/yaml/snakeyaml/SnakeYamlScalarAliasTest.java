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
package de.splatgames.aether.datafixers.codec.yaml.snakeyaml;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Copies and converts YAML whose aliases refer to texts and binary values. SnakeYAML gives every reference the same
 * Java object and does not count such aliases. The adapter makes such a value once and lets all its places share it,
 * so many aliases to a long value cost little memory and are accepted.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps with aliases to texts and binary values")
class SnakeYamlScalarAliasTest {

    /** More references than the walks meet before they tell values apart by identity. */
    private static final int MANY = 20_000;

    /**
     * Returns YAML with one binary value and a list of references to it.
     */
    static String binary(final int bytes, final int references) {
        return "a: &a !!binary " + Base64.getEncoder().encodeToString(new byte[bytes]) + "\nb: [" + refs(references) + "]\n";
    }

    /**
     * Returns YAML with one text and a list of references to it.
     */
    static String text(final int length, final int references) {
        return "a: &a " + "x".repeat(length) + "\nb: [" + refs(references) + "]\n";
    }

    private static String refs(final int references) {
        return String.join(",", Collections.nCopies(references, "*a"));
    }

    @Test
    @DisplayName("many aliases to a long binary value share few copies in wrap, unwrap and conversions")
    void binaryInManyPlaces() {
        final Object loaded = new Yaml().load(binary(10_000, MANY));

        assertThat(distinct(((Map<?, ?>) SnakeYamlOps.wrap(loaded)).get("b"))).isLessThan(MANY / 10);
        assertThat(distinct(((Map<?, ?>) SnakeYamlOps.unwrap(loaded)).get("b"))).isLessThan(MANY / 10);
        assertThat(distinct(((Map<?, ?>) SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", loaded)).get("k"),
                "b")).isLessThan(MANY / 10);
        final JsonElement json = GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded);
        assertThat(json.getAsJsonObject().getAsJsonArray("b")).hasSize(MANY);
    }

    @Test
    @DisplayName("many aliases to a long text are wrapped and converted, and all places hold the one text")
    void textInManyPlaces() {
        final Map<?, ?> loaded = new Yaml().load(text(1_000, MANY));

        assertThat(distinct(((Map<?, ?>) SnakeYamlOps.wrap(loaded)).get("b"))).isEqualTo(1);
        final JsonNode json = new Dynamic<>(SnakeYamlOps.INSTANCE, (Object) loaded).convert(JacksonJsonOps.INSTANCE)
                .value();
        assertThat(json.get("b")).hasSize(MANY);
    }

    /**
     * Returns the number of distinct objects in a list, told apart by identity.
     */
    private static int distinct(final Object list) {
        final Set<Object> objects = Collections.newSetFromMap(new IdentityHashMap<>());
        objects.addAll((List<?>) list);
        return objects.size();
    }

    /**
     * Returns the number of distinct objects in the list under a key of a map, told apart by identity.
     */
    private static int distinct(final Object map, final String key) {
        return distinct(((Map<?, ?>) map).get(key));
    }

    @Test
    @DisplayName("a binary value used a few times is copied once and keeps its place everywhere")
    void fewReferences() {
        final Map<?, ?> loaded = new Yaml().load(binary(16, 3));
        final byte[] original = (byte[]) loaded.get("a");

        final Map<?, ?> wrapped = (Map<?, ?>) SnakeYamlOps.wrap(loaded);

        final List<?> references = (List<?>) wrapped.get("b");
        assertThat(references).hasSize(3).allSatisfy(reference -> assertThat(reference).isEqualTo(original));
        assertThat(references.get(0)).isNotSameAs(original);
        assertThat(GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded).toString())
                .contains(Base64.getEncoder().encodeToString(original));
    }

    @Test
    @DisplayName("a tree built in Java that holds one long text in many places is wrapped like aliases")
    void javaTree() {
        final String text = "y".repeat(1_000);
        final List<Object> list = new ArrayList<>();
        for (int i = 0; i < MANY; i++) {
            list.add(text);
        }

        assertThat(distinct(SnakeYamlOps.wrap(list))).isEqualTo(1);
    }
}
