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


package de.splatgames.aether.datafixers.cli.format;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Output of deeply nested documents: the writers must not indent each line by its depth, so that the output stays
 * within a few times the size of the compact input.
 */
@DisplayName("Output of deeply nested documents")
class DeepOutputTest {

    /**
     * Returns a document nested {@code depth} levels deep with {@code fields} numbers on each level.
     */
    static JsonNode deep(final int depth, final int fields) {
        final ObjectNode root = JsonNodeFactory.instance.objectNode();
        ObjectNode level = root;
        for (int d = 0; d < depth; d++) {
            for (int f = 0; f < fields; f++) {
                level.put("f" + f, f);
            }
            level = level.putObject("n");
        }
        level.put("end", true);
        return root;
    }

    static Stream<FormatHandler<?>> handlers() {
        return Stream.of(new JsonGsonFormatHandler(), new JsonJacksonFormatHandler(), new YamlSnakeYamlFormatHandler(),
                new YamlJacksonFormatHandler(), new XmlJacksonFormatHandler());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("handlers")
    @DisplayName("are written within a few times the compact input, also when pretty output is asked for")
    void staysSmall(final FormatHandler<?> handler) {
        final JsonNode tree = deep(400, 20);
        final int input = tree.toString().length();

        final String pretty = write(handler, tree, true);
        final String compact = write(handler, tree, false);

        assertThat(pretty.length()).isLessThan(3 * input);
        assertThat(compact.length()).isLessThan(3 * input);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("handlers")
    @DisplayName("are read back as they were written")
    void roundTrip(final FormatHandler<?> handler) {
        final JsonNode tree = deep(40, 3);

        final JsonNode reread = read(handler, write(handler, tree, true));

        JsonNode level = reread;
        for (int d = 0; d < 40; d++) {
            assertThat(level.get("f2").asInt()).isEqualTo(2);
            level = level.get("n");
        }
        assertThat(level.get("end").asText()).isEqualTo("true");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("handlers")
    @DisplayName("documents up to 32 levels keep their pretty output")
    void shallowStaysPretty(final FormatHandler<?> handler) {
        final JsonNode tree = deep(OutputShape.MAX_INDENTED_DEPTH - 1, 2);

        final String pretty = write(handler, tree, true);

        assertThat(pretty.lines().count()).isGreaterThan(OutputShape.MAX_INDENTED_DEPTH);
    }

    @Test
    @DisplayName("toml-jackson refuses a document whose dotted keys would be far longer than the input")
    void tomlDottedKeys() {
        final TomlJacksonFormatHandler handler = new TomlJacksonFormatHandler();
        final JsonNode tree = deep(2_000, 20);

        assertThatThrownBy(() -> handler.serializePretty(tree)).hasMessageContaining("dotted keys");
        assertThatThrownBy(() -> handler.serialize(tree)).hasMessageContaining("dotted keys");
        assertThat(handler.serialize(deep(20, 3))).contains("n.n.f2 = 2");
    }

    @Test
    @DisplayName("the depth is measured without recursion")
    void veryDeep() {
        final JsonNode tree = deep(100_000, 0);

        assertThat(OutputShape.isDeep(tree)).isTrue();
        assertThat(OutputShape.isDeep(deep(OutputShape.MAX_INDENTED_DEPTH - 1, 0))).isFalse();
        assertThat(OutputShape.isDeep(deep(OutputShape.MAX_INDENTED_DEPTH, 0))).isTrue();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String write(final FormatHandler handler, final JsonNode tree, final boolean pretty) {
        final Object data = handler.ops().convertTo(JacksonJsonOps.INSTANCE, tree);
        return pretty ? handler.serializePretty(data) : handler.serialize(data);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static JsonNode read(final FormatHandler handler, final String text) {
        return (JsonNode) JacksonJsonOps.INSTANCE.convertTo(handler.ops(), handler.parse(text));
    }

    @Test
    @DisplayName("every format is covered")
    void allFormats() {
        assertThat(handlers().map(FormatHandler::formatId).toList()).containsAll(List.of("json-gson", "json-jackson",
                "yaml-snakeyaml", "yaml-jackson", "xml-jackson"));
    }
}
