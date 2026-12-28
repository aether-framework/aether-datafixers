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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Copies and converts YAML whose aliases refer to texts and binary values. SnakeYAML gives every reference the same
 * Java object and does not count such aliases, so the adapter counts their length.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("SnakeYamlOps with aliases to texts and binary values")
class SnakeYamlScalarAliasTest {

    private static final String MESSAGE = "Texts, numbers or binary values that occur more than once repeat more than "
            + SnakeYamlOps.MAX_REPEATED_TEXT + " characters";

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
    @DisplayName("aliases to a binary value beyond MAX_REPEATED_TEXT bytes are refused by wrap, unwrap and conversions")
    void binaryBeyondTheLimit() {
        final Object loaded = new Yaml().load(binary(10_000, SnakeYamlOps.MAX_REPEATED_TEXT / 10_000 + 2));

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MESSAGE);
        assertThatThrownBy(() -> SnakeYamlOps.unwrap(loaded)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GsonOps.INSTANCE.convertTo(SnakeYamlOps.INSTANCE, loaded))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
        assertThatThrownBy(() -> SnakeYamlOps.INSTANCE.set(new LinkedHashMap<>(), "k", loaded))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("aliases to a text beyond MAX_REPEATED_TEXT characters are refused by wrap and conversions")
    void textBeyondTheLimit() {
        final Object loaded = new Yaml().load(text(1_000, SnakeYamlOps.MAX_REPEATED_TEXT / 1_000 + 2));

        assertThatThrownBy(() -> SnakeYamlOps.wrap(loaded)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MESSAGE);
        assertThatThrownBy(() -> new Dynamic<>(SnakeYamlOps.INSTANCE, loaded).convert(JacksonJsonOps.INSTANCE))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(MESSAGE);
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
    @DisplayName("a tree built in Java that holds one long text in many places counts like aliases")
    void javaTree() {
        final String text = "y".repeat(1_000);
        final List<Object> list = new ArrayList<>();
        for (int i = 0; i < SnakeYamlOps.MAX_REPEATED_TEXT / 1_000 + 2; i++) {
            list.add(text);
        }

        assertThatThrownBy(() -> SnakeYamlOps.wrap(list)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage(MESSAGE);
        assertThat(SnakeYamlOps.wrap(list.subList(0, 100))).isInstanceOf(List.class);
    }
}
