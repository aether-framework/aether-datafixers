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

import org.jetbrains.annotations.NotNull;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link YamlJacksonFormatHandler}.
 *
 * @author Erik Pförtner
 * @since 0.5.0
 */
@DisplayName("YamlJacksonFormatHandler")
class YamlJacksonFormatHandlerTest {

    private static final YAMLMapper MAPPER = new YAMLMapper();
    private YamlJacksonFormatHandler handler;

    @BeforeEach
    void setUp() {
        this.handler = new YamlJacksonFormatHandler();
    }

    @Nested
    @DisplayName("formatId()")
    class FormatId {

        @Test
        @DisplayName("returns 'yaml-jackson'")
        void returnsCorrectId() {
            assertThat(handler.formatId()).isEqualTo("yaml-jackson");
        }
    }

    @Nested
    @DisplayName("description()")
    class Description {

        @Test
        @DisplayName("returns non-empty description containing 'Jackson'")
        void returnsDescription() {
            assertThat(handler.description()).isNotEmpty();
            assertThat(handler.description()).contains("Jackson");
        }
    }

    @Nested
    @DisplayName("fileExtensions()")
    class FileExtensions {

        @Test
        @DisplayName("includes 'yaml' and 'yml' extensions")
        void includesYamlExtensions() {
            assertThat(handler.fileExtensions()).contains("yaml", "yml");
        }
    }

    @Nested
    @DisplayName("ops()")
    class Ops {

        @Test
        @DisplayName("returns JacksonYamlOps.INSTANCE")
        void returnsJacksonYamlOps() {
            assertThat(handler.ops()).isSameAs(JacksonYamlOps.INSTANCE);
        }
    }

    @Nested
    @DisplayName("parse()")
    class Parse {

        @Test
        @DisplayName("parses simple YAML object")
        void parsesSimpleObject() {
            final String yaml = "name: test\nvalue: 42";

            final JsonNode result = handler.parse(yaml);

            assertThat(result.isObject()).isTrue();
            assertThat(result.get("name").asText()).isEqualTo("test");
            assertThat(result.get("value").asInt()).isEqualTo(42);
        }

        @Test
        @DisplayName("parses YAML array")
        void parsesArray() {
            final String yaml = "- 1\n- 2\n- 3";

            final JsonNode result = handler.parse(yaml);

            assertThat(result.isArray()).isTrue();
            assertThat(result).hasSize(3);
        }

        @Test
        @DisplayName("parses nested YAML")
        void parsesNestedYaml() {
            final String yaml = "outer:\n  inner:\n    value: deep";

            final JsonNode result = handler.parse(yaml);

            assertThat(result.get("outer").get("inner").get("value").asText()).isEqualTo("deep");
        }

        @Test
        @DisplayName("throws FormatParseException on invalid YAML")
        void throwsOnInvalidYaml() {
            final String invalidYaml = "key: [invalid";

            assertThatThrownBy(() -> handler.parse(invalidYaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("Failed to parse YAML");
        }

        @ParameterizedTest
        @ValueSource(strings = {"a: 1\n---\nb: 2\n", "{\"a\":1}{\"b\":2}", "a: 1\n...\n---\nb: 2\n"})
        @DisplayName("throws FormatParseException on content that would be lost")
        void throwsOnMoreContent(@NotNull final String content) {
            assertThatThrownBy(() -> handler.parse(content)).isInstanceOf(FormatParseException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"a: &x long text\nb: *x\n", "a: &x [1, 2]\nb: [*x]\n",
            "- &id001 Imported from the old system\n- *id001\n"})
        @DisplayName("throws FormatParseException on an alias instead of reading it as the text of its name")
        void throwsOnAlias(@NotNull final String content) {
            assertThatThrownBy(() -> handler.parse(content))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse YAML: An alias of YAML cannot be read with yaml-jackson;"
                            + " read the file with yaml-snakeyaml (line ");
        }

        @Test
        @DisplayName("throws FormatParseException on an alias as a key")
        void throwsOnAliasAsKey() {
            assertThatThrownBy(() -> handler.parse("a: &x k\n*x : 1\n")).isInstanceOf(FormatParseException.class);
        }

        @Test
        @DisplayName("reads what yaml-snakeyaml writes for data that a migration filled with one text")
        void readsTheOutputOfSnakeYaml() {
            final String note = "Imported from the old system, please check the values of this entry by hand.";
            final java.util.List<Object> entries = new java.util.ArrayList<>();
            for (int i = 0; i < 100; i++) {
                entries.add(new java.util.LinkedHashMap<>(Map.of("note", note)));
            }

            final String written = new YamlSnakeYamlFormatHandler().serializePretty(entries);
            final JsonNode read = handler.parse(written);

            assertThat(read).hasSize(100);
            read.forEach(entry -> assertThat(entry.get("note").asText()).isEqualTo(note));
            assertThat(new YamlSnakeYamlFormatHandler().parse(handler.serializePretty(read))).isEqualTo(entries);
        }

        @ParameterizedTest
        @ValueSource(strings = {"a: 1\n...\n", "---\na: 1\n", "a: 1\n# end\n"})
        @DisplayName("reads a file with a single document and markers")
        void readsMarkers(@NotNull final String content) {
            assertThat(handler.parse(content).get("a").intValue()).isEqualTo(1);
        }

        @Test
        @DisplayName("throws FormatParseException on empty string")
        void throwsOnEmptyString() {
            assertThatThrownBy(() -> handler.parse(""))
                    .isInstanceOf(FormatParseException.class);
        }

        @Test
        @DisplayName("throws FormatParseException on whitespace only")
        void throwsOnWhitespaceOnly() {
            assertThatThrownBy(() -> handler.parse("   \n\t  "))
                    .isInstanceOf(FormatParseException.class);
        }

        @Test
        @DisplayName("parses empty YAML object")
        void parsesEmptyObject() {
            final JsonNode result = handler.parse("{}");
            assertThat(result.isObject()).isTrue();
            assertThat(result.size()).isZero();
        }

        @Test
        @DisplayName("parses empty YAML array")
        void parsesEmptyArray() {
            final JsonNode result = handler.parse("[]");
            assertThat(result.isArray()).isTrue();
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("parses YAML with boolean values")
        void parsesBooleanValues() {
            final String yaml = "enabled: true\ndisabled: false";
            final JsonNode result = handler.parse(yaml);
            assertThat(result.get("enabled").asBoolean()).isTrue();
            assertThat(result.get("disabled").asBoolean()).isFalse();
        }

        @Test
        @DisplayName("parses YAML with null value")
        void parsesNullValue() {
            final String yaml = "value: null\nother: ~";
            final JsonNode result = handler.parse(yaml);
            assertThat(result.get("value").isNull()).isTrue();
            assertThat(result.get("other").isNull()).isTrue();
        }

        @Test
        @DisplayName("parses YAML with multiline string")
        void parsesMultilineString() {
            final String yaml = "description: |\n  This is a\n  multiline string";
            final JsonNode result = handler.parse(yaml);
            assertThat(result.get("description").asText()).contains("This is a");
            assertThat(result.get("description").asText()).contains("multiline string");
        }

        @Test
        @DisplayName("parses YAML with inline list")
        void parsesInlineList() {
            final String yaml = "items: [a, b, c]";
            final JsonNode result = handler.parse(yaml);
            assertThat(result.get("items").isArray()).isTrue();
            assertThat(result.get("items")).hasSize(3);
        }

        @Test
        @DisplayName("parses YAML with inline map")
        void parsesInlineMap() {
            final String yaml = "config: {key: value, num: 42}";
            final JsonNode result = handler.parse(yaml);
            assertThat(result.get("config").isObject()).isTrue();
            assertThat(result.get("config").get("key").asText()).isEqualTo("value");
            assertThat(result.get("config").get("num").asInt()).isEqualTo(42);
        }
    }

    @Nested
    @DisplayName("serialize()")
    class Serialize {

        @Test
        @DisplayName("serializes JsonNode to YAML string")
        void serializesToYamlString() {
            final ObjectNode obj = MAPPER.createObjectNode();
            obj.put("name", "test");
            obj.put("value", 42);

            final String result = handler.serialize(obj);

            assertThat(result).isNotEmpty();
            assertThat(result).contains("name");
            assertThat(result).contains("test");
            assertThat(result).contains("value");
            assertThat(result).contains("42");
        }
    }

    @Nested
    @DisplayName("serializePretty()")
    class SerializePretty {

        @Test
        @DisplayName("serializes YAML with formatting")
        void serializesWithFormatting() {
            final ObjectNode obj = MAPPER.createObjectNode();
            obj.put("name", "test");
            final ObjectNode nested = MAPPER.createObjectNode();
            nested.put("key", "value");
            obj.set("nested", nested);

            final String result = handler.serializePretty(obj);

            assertThat(result).contains("\n");
            assertThat(result).contains("name");
            assertThat(result).contains("nested");
        }
    }

    @Nested
    @DisplayName("Round-trip")
    class RoundTrip {

        @Test
        @DisplayName("parse -> serialize preserves data")
        void roundTripPreservesData() {
            final String original = "name: test\nvalue: 42\nnested:\n  key: value";

            final JsonNode parsed = handler.parse(original);
            final String serialized = handler.serializePretty(parsed);
            final JsonNode reparsed = handler.parse(serialized);

            assertThat(reparsed.get("name").asText()).isEqualTo(parsed.get("name").asText());
            assertThat(reparsed.get("value").asInt()).isEqualTo(parsed.get("value").asInt());
            assertThat(reparsed.get("nested").get("key").asText())
                    .isEqualTo(parsed.get("nested").get("key").asText());
        }

        @ParameterizedTest
        @ValueSource(strings = {"1.10", "0.12345678901234567890123", "100.0", "1.5E-10", "1.0E+5",
                "1.0E+400", "-2.50", "7", "12345678901234567890", "-0.0", "0.0",
                ".inf", "-.inf", ".nan"})
        @DisplayName("numbers keep all their digits")
        void keepsDigits(@NotNull final String number) {
            final JsonNode data = handler.parse("d: " + number);

            assertThat(handler.serialize(data)).isEqualToNormalizingNewlines("---\nd: " + number + "\n");
            assertThat(handler.serializePretty(data)).isEqualToNormalizingNewlines("---\nd: " + number + "\n");
        }

        @ParameterizedTest
        @ValueSource(strings = {".nan", ".inf", "-.inf", ".NaN"})
        @DisplayName("a decimal after infinity or NaN keeps all its digits")
        void keepsDigitsAfterNonFinite(@NotNull final String before) {
            final String yaml = "---\na: " + before + "\nb: 3.14159265358979323846264338327950288\n"
                    + "c: [" + before + ", 0.10000000000000000001]\n";

            final String written = before.toLowerCase(Locale.ROOT);

            assertThat(handler.serialize(handler.parse(yaml))).isEqualToNormalizingNewlines("---\na: " + written
                    + "\nb: 3.14159265358979323846264338327950288\nc:\n- " + written + "\n- 0.10000000000000000001\n");
        }

        @Test
        @DisplayName("a number that Java cannot hold is a parse error")
        void hugeExponentIsAParseError() {
            for (final String number : new String[]{"1.0e+9999999999", "!!float 1e9999999999", "!!float x"}) {
                assertThatThrownBy(() -> handler.parse("n: " + number)).as(number)
                        .isInstanceOf(FormatParseException.class)
                        .hasMessageContaining("Failed to parse YAML");
            }
        }

        @Test
        @DisplayName("infinity and NaN of a migration are written in the spelling of YAML")
        void writesInfinityAndNaN() {
            final JsonNode data = JacksonYamlOps.INSTANCE.set(JacksonYamlOps.INSTANCE.emptyMap(), "d",
                    JacksonYamlOps.INSTANCE.createDouble(Double.NaN));

            assertThat(handler.serialize(data)).isEqualToNormalizingNewlines("---\nd: .nan\n");
        }

        @ParameterizedTest
        @CsvSource({"06E1,60.0", "6E+1,60.0", "-9.e1,-90.0", "1E+2,1.0E+2", "25E1,2.5E+2"})
        @DisplayName("a decimal with an exponent is written so that writing it again gives the same text")
        void exponentSpellingIsStable(@NotNull final String number, @NotNull final String written) {
            final String once = handler.serialize(handler.parse("--- " + number + "\n"));

            assertThat(once).isEqualToNormalizingNewlines("--- " + written + "\n");
            assertThat(handler.serialize(handler.parse(once))).isEqualTo(once);
        }

        @ParameterizedTest
        @CsvSource({"0.0000001,1.0E-7", "1E+5,1.0E+5", "5.,5.0", "-3e5,-3.0E+5"})
        @DisplayName("a decimal always has a point, so every YAML parser reads a decimal")
        void writesDecimalPoint(@NotNull final String number, @NotNull final String written) {
            final String text = handler.serialize(handler.parse("d: " + number));

            assertThat(text).isEqualToNormalizingNewlines("---\nd: " + written + "\n");
            assertThat(new Yaml().<Map<String, Object>>load(text).get("d")).isEqualTo(Double.valueOf(number));
        }

        @ParameterizedTest
        @ValueSource(strings = {"0E6", "0E-7", "0.0E+6", "-0E+3", "0e0"})
        @DisplayName("a zero with an exponent is written as 0.0, so writing it again gives the same text")
        void zeroWithExponentIsStable(@NotNull final String number) {
            final String once = handler.serialize(handler.parse("d: " + number));
            final String twice = handler.serialize(handler.parse(once));

            assertThat(once).isEqualToNormalizingNewlines(number.startsWith("-") ? "---\nd: -0.0\n" : "---\nd: 0.0\n");
            assertThat(twice).isEqualTo(once);
        }
    }
}
