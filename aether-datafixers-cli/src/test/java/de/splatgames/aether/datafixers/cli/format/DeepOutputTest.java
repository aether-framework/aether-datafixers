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
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that the written text of deeply nested data stays within a small multiple of its input: indentation is
 * left out beyond {@link FormatHandler#MAX_INDENTED_DEPTH} levels, and TOML refuses a text that grows with its paths.
 *
 * @author Erik Pförtner
 * @since 1.0.0
 */
@DisplayName("Written text of deeply nested data")
class DeepOutputTest {

    /**
     * The values in the innermost map of the generated documents.
     */
    private static final int VALUES = 20_000;

    /**
     * The built-in formats that can indent, with the depth of their test document.
     */
    enum Indented {
        JSON_GSON(JsonGsonFormatHandler::new, 200),
        JSON_JACKSON(JsonJacksonFormatHandler::new, 200),
        YAML_JACKSON(YamlJacksonFormatHandler::new, 200),
        YAML_SNAKEYAML(YamlSnakeYamlFormatHandler::new, 45),
        XML_JACKSON(XmlJacksonFormatHandler::new, 200);

        private final Supplier<FormatHandler<?>> handler;

        private final int depth;

        Indented(@NotNull final Supplier<FormatHandler<?>> handler, final int depth) {
            this.handler = handler;
            this.depth = depth;
        }

        /**
         * Returns a document with maps {@code depth} levels deep and many values in the innermost one.
         */
        @NotNull
        String document(final int levels, final int values) {
            return switch (this) {
                case JSON_GSON, JSON_JACKSON -> "{\"a\":".repeat(levels - 1) + "{"
                        + IntStream.range(0, values).mapToObj(i -> "\"k" + i + "\":1").collect(Collectors.joining(","))
                        + "}" + "}".repeat(levels - 1);
                case YAML_JACKSON, YAML_SNAKEYAML -> "{a: ".repeat(levels - 1) + "{"
                        + IntStream.range(0, values).mapToObj(i -> "k" + i + ": 1").collect(Collectors.joining(", "))
                        + "}" + "}".repeat(levels - 1) + "\n";
                case XML_JACKSON -> "<r>" + "<a>".repeat(levels - 1)
                        + IntStream.range(0, values).mapToObj(i -> "<k" + i + ">1</k" + i + ">")
                        .collect(Collectors.joining()) + "</a>".repeat(levels - 1) + "</r>";
            };
        }

        /**
         * Parses a document and writes it again.
         */
        @NotNull
        @SuppressWarnings("unchecked")
        String rewrite(@NotNull final String document, final boolean pretty) {
            final FormatHandler<Object> format = (FormatHandler<Object>) this.handler.get();
            return format.serialize(format.parse(document), document, pretty);
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Indented.class)
    @DisplayName("deep data is written at most about as long as its input, with and without pretty printing")
    void deepDataStaysShort(final Indented format) {
        final String document = format.document(format.depth, VALUES);

        assertThat(format.rewrite(document, true).length()).isLessThan(2 * document.length() + 1000);
        assertThat(format.rewrite(document, false).length()).isLessThan(2 * document.length() + 1000);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Indented.class)
    @DisplayName("data MAX_INDENTED_DEPTH levels deep is indented, and one level more is written compact")
    void indentedUpToTheLimit(final Indented format) {
        final String fits = format.document(FormatHandler.MAX_INDENTED_DEPTH, 3);
        final String deeper = format.document(FormatHandler.MAX_INDENTED_DEPTH + 1, 3);
        final String indentation = "\n" + " ".repeat(2 * (FormatHandler.MAX_INDENTED_DEPTH - 1));

        assertThat(format.rewrite(fits, true)).contains(indentation);
        assertThat(format.rewrite(deeper, true)).doesNotContain("\n  ");
        assertThat(format.rewrite(deeper, false)).doesNotContain("\n  ");
    }

    @ParameterizedTest(name = "{0} levels of lists that share one list")
    @ValueSource(ints = {20, 31})
    @DisplayName("lists shared at every level are measured without walking every path")
    void sharedListsAreWalkedOnce(final int levels) {
        Object value = new ArrayList<>(List.of(1));
        for (int i = 0; i < levels; i++) {
            value = new ArrayList<>(List.of(value, value));
        }

        assertThat(Nesting.deeperThanCollections(value, FormatHandler.MAX_INDENTED_DEPTH)).isFalse();
        assertThat(Nesting.deeperThanCollections(value, levels)).isTrue();
        assertThat(Nesting.deeperThanCollections(value, levels + 1)).isFalse();
    }

    @Test
    @DisplayName("TOML refuses a text more than MAX_OUTPUT_GROWTH times as long as a deeply nested input")
    void tomlRefusesLongPaths() {
        final TomlJacksonFormatHandler format = new TomlJacksonFormatHandler();
        final String document = "a = " + "{a = ".repeat(99) + "{"
                + IntStream.range(0, 60_000).mapToObj(i -> "k" + i + " = 1").collect(Collectors.joining(", "))
                + "}" + "}".repeat(99) + "\n";

        assertThatThrownBy(() -> format.serialize(format.parse(document), document, true))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("The TOML text would be more than " + TomlJacksonFormatHandler.MAX_OUTPUT_GROWTH
                        + " times as long as the data in compact JSON, because TOML writes the full path of every"
                        + " nested value; nest the data less deeply or use another format");
    }

    @Test
    @DisplayName("TOML writes data that a fix made far longer than the input")
    void tomlWritesDataAddedByAFix() {
        final TomlJacksonFormatHandler format = new TomlJacksonFormatHandler();
        final String document = "[entries]\n" + IntStream.range(0, 5_000).mapToObj(i -> "e" + i + " = {}")
                .collect(Collectors.joining("\n")) + "\n";
        final JsonNode data = format.parse(document);
        // A fix adds a default of 50 fields to every entry
        data.get("entries").properties().forEach(entry -> {
            final ObjectNode defaults = (ObjectNode) entry.getValue();
            for (int i = 0; i < 50; i++) {
                defaults.put("field" + i, i);
            }
        });

        final String written = format.serialize(data, document, false);

        assertThat(written.length()).isGreaterThan(TomlJacksonFormatHandler.MAX_OUTPUT_GROWTH * document.length())
                .isGreaterThan(TomlJacksonFormatHandler.MIN_OUTPUT_LIMIT);
        assertThat(written).contains("entries.e4999.field49 = 49");
    }

    @Test
    @DisplayName("TOML writes a text with short paths, and any text up to MIN_OUTPUT_LIMIT characters")
    void tomlWritesShortPaths() {
        final TomlJacksonFormatHandler format = new TomlJacksonFormatHandler();
        final String flat = "[a.b]\n" + IntStream.range(0, 60_000).mapToObj(i -> "k" + i + " = 1")
                .collect(Collectors.joining("\n")) + "\n";
        final String small = "a = " + "{a = ".repeat(99) + "{k = 1}" + "}".repeat(99) + "\n";

        assertThat(format.serialize(format.parse(flat), flat, true)).contains("a.b.k59999 = 1");
        assertThat(format.serialize(format.parse(small), small, false)).endsWith(".a.k = 1\n");
    }
}
