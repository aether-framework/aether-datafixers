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
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link TomlJacksonFormatHandler}.
 *
 * @author Erik Pförtner
 * @since 0.5.0
 */
@DisplayName("TomlJacksonFormatHandler")
class TomlJacksonFormatHandlerTest {

    private static final TomlMapper MAPPER = new TomlMapper();
    private TomlJacksonFormatHandler handler;

    @BeforeEach
    void setUp() {
        this.handler = new TomlJacksonFormatHandler();
    }

    @Nested
    @DisplayName("formatId()")
    class FormatId {

        @Test
        @DisplayName("returns 'toml-jackson'")
        void returnsCorrectId() {
            assertThat(handler.formatId()).isEqualTo("toml-jackson");
        }
    }

    @Nested
    @DisplayName("description()")
    class Description {

        @Test
        @DisplayName("returns non-empty description containing 'TOML' and 'Jackson'")
        void returnsDescription() {
            assertThat(handler.description()).isNotEmpty();
            assertThat(handler.description()).contains("TOML");
            assertThat(handler.description()).contains("Jackson");
        }
    }

    @Nested
    @DisplayName("fileExtensions()")
    class FileExtensions {

        @Test
        @DisplayName("includes 'toml' extension")
        void includesTomlExtension() {
            assertThat(handler.fileExtensions()).contains("toml");
        }
    }

    @Nested
    @DisplayName("ops()")
    class Ops {

        @Test
        @DisplayName("returns JacksonTomlOps.INSTANCE")
        void returnsJacksonTomlOps() {
            assertThat(handler.ops()).isSameAs(JacksonTomlOps.INSTANCE);
        }
    }

    @Nested
    @DisplayName("parse()")
    class Parse {

        @Test
        @DisplayName("parses simple TOML document")
        void parsesSimpleDocument() {
            final String toml = "name = \"test\"\nvalue = 42";

            final JsonNode result = handler.parse(toml);

            assertThat(result.isObject()).isTrue();
            assertThat(result.get("name").asText()).isEqualTo("test");
            assertThat(result.get("value").asInt()).isEqualTo(42);
        }

        @Test
        @DisplayName("parses TOML with table (section)")
        void parsesTable() {
            final String toml = "[server]\nhost = \"localhost\"\nport = 8080";

            final JsonNode result = handler.parse(toml);

            assertThat(result.get("server").isObject()).isTrue();
            assertThat(result.get("server").get("host").asText()).isEqualTo("localhost");
            assertThat(result.get("server").get("port").asInt()).isEqualTo(8080);
        }

        @Test
        @DisplayName("parses nested TOML tables")
        void parsesNestedTables() {
            final String toml = "[database.connection]\nurl = \"jdbc:mysql://localhost\"";

            final JsonNode result = handler.parse(toml);

            assertThat(result.get("database").get("connection").get("url").asText())
                    .isEqualTo("jdbc:mysql://localhost");
        }

        @Test
        @DisplayName("throws FormatParseException on invalid TOML")
        void throwsOnInvalidToml() {
            final String invalidToml = "key = [invalid";

            assertThatThrownBy(() -> handler.parse(invalidToml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("Failed to parse TOML");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   \n\t  ", "\r\n", "# no settings yet\n", "  # one\n\n# two"})
        @DisplayName("an empty text, or one with only blanks and comments, is an empty table")
        void blankTextIsAnEmptyTable(@NotNull final String toml) {
            final JsonNode result = handler.parse(toml);

            assertThat(result.isObject()).isTrue();
            assertThat(result.isEmpty()).isTrue();
        }

        @ParameterizedTest
        @ValueSource(strings = {"\u001F", "\u2028", "\u00A0", "\f", "\r", "\u000B"})
        @DisplayName("a text of other blank characters is no TOML and stays a parse error")
        void otherBlankCharactersAreAnError(@NotNull final String toml) {
            assertThatThrownBy(() -> handler.parse(toml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse TOML: ");
        }

        @Test
        @DisplayName("an empty table is written as empty text and read back as an empty table")
        void emptyTableRoundTrips() {
            final JsonNode empty = JacksonTomlOps.INSTANCE.emptyMap();

            assertThat(handler.serialize(empty)).isEmpty();
            assertThat(handler.serializePretty(empty)).isEmpty();
            assertThat(handler.parse(handler.serialize(empty))).isEqualTo(empty);
            assertThat(handler.parse(handler.serializePretty(empty))).isEqualTo(empty);
        }

        @Test
        @DisplayName("parses TOML with boolean values")
        void parsesBooleanValues() {
            final String toml = "enabled = true\ndisabled = false";
            final JsonNode result = handler.parse(toml);
            assertThat(result.get("enabled").asBoolean()).isTrue();
            assertThat(result.get("disabled").asBoolean()).isFalse();
        }

        @Test
        @DisplayName("parses TOML with array")
        void parsesArray() {
            final String toml = "numbers = [1, 2, 3]";
            final JsonNode result = handler.parse(toml);
            assertThat(result.get("numbers").isArray()).isTrue();
            assertThat(result.get("numbers")).hasSize(3);
            assertThat(result.get("numbers").get(0).asInt()).isEqualTo(1);
        }

        @Test
        @DisplayName("parses TOML with string array")
        void parsesStringArray() {
            final String toml = "tags = [\"alpha\", \"beta\", \"gamma\"]";
            final JsonNode result = handler.parse(toml);
            assertThat(result.get("tags").isArray()).isTrue();
            assertThat(result.get("tags").get(0).asText()).isEqualTo("alpha");
        }

        @Test
        @DisplayName("parses TOML with inline table")
        void parsesInlineTable() {
            final String toml = "point = { x = 1, y = 2 }";
            final JsonNode result = handler.parse(toml);
            assertThat(result.get("point").isObject()).isTrue();
            assertThat(result.get("point").get("x").asInt()).isEqualTo(1);
            assertThat(result.get("point").get("y").asInt()).isEqualTo(2);
        }

        @Test
        @DisplayName("parses TOML with multiline basic string")
        void parsesMultilineString() {
            final String toml = "description = \"\"\"\nThis is a\nmultiline string\"\"\"";
            final JsonNode result = handler.parse(toml);
            assertThat(result.get("description").asText()).contains("This is a");
        }

        @Test
        @DisplayName("parses TOML with floating point numbers")
        void parsesFloatingPoint() {
            final String toml = "pi = 3.14159\nnegative = -0.5";
            final JsonNode result = handler.parse(toml);
            assertThat(result.get("pi").asDouble()).isEqualTo(3.14159);
            assertThat(result.get("negative").asDouble()).isEqualTo(-0.5);
        }
    }

    @Nested
    @DisplayName("serialize()")
    class Serialize {

        @Test
        @DisplayName("serializes JsonNode to TOML string")
        void serializesToTomlString() {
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
        @DisplayName("serializes TOML with formatting")
        void serializesWithFormatting() {
            final ObjectNode obj = MAPPER.createObjectNode();
            obj.put("name", "test");
            final ObjectNode nested = MAPPER.createObjectNode();
            nested.put("key", "value");
            obj.set("config", nested);

            final String result = handler.serializePretty(obj);

            assertThat(result).contains("name");
            assertThat(result).contains("config");
        }
    }

    @Nested
    @DisplayName("Round-trip")
    class RoundTrip {

        @Test
        @DisplayName("parse -> serialize preserves data")
        void roundTripPreservesData() {
            final String original = "name = \"test\"\nvalue = 42\n\n[config]\nkey = \"value\"";

            final JsonNode parsed = handler.parse(original);
            final String serialized = handler.serializePretty(parsed);
            final JsonNode reparsed = handler.parse(serialized);

            assertThat(reparsed.get("name").asText()).isEqualTo(parsed.get("name").asText());
            assertThat(reparsed.get("value").asInt()).isEqualTo(parsed.get("value").asInt());
            assertThat(reparsed.get("config").get("key").asText())
                    .isEqualTo(parsed.get("config").get("key").asText());
        }
    }

    @Nested
    @DisplayName("Written text")
    class WrittenText {

        @ParameterizedTest
        @ValueSource(strings = {"# only a comment\n", "a = inf", "a = -inf", "a = nan", "ratio = 2.0\nn = 2",
                "version = 1.10"})
        @DisplayName("can be read again and gives the same data")
        void canBeReadAgain(@NotNull final String toml) throws Exception {
            final JsonNode data = handler.parse(toml);

            assertThat(MAPPER.readTree(handler.serialize(data))).isEqualTo(MAPPER.readTree(toml));
            assertThat(MAPPER.readTree(handler.serializePretty(data))).isEqualTo(MAPPER.readTree(toml));
        }

        @Test
        @DisplayName("keeps a decimal without a fraction")
        void keepsDecimalWithoutFraction() {
            final JsonNode data = handler.parse("ratio = 2.0\nn = 2");

            assertThat(handler.serialize(data)).isEqualToNormalizingNewlines("ratio = 2.0\nn = 2\n");
            assertThat(handler.serializePretty(data)).isEqualToNormalizingNewlines("ratio = 2.0\nn = 2\n");
        }

        @Test
        @DisplayName("keeps every digit and the sign of a long integer")
        void keepsLongIntegers() {
            final String toml = "a = 1234567890123456789\nb = -9223372036854775808\nc = -123456789012345678901\n";

            assertThat(handler.serialize(handler.parse(toml))).isEqualToNormalizingNewlines(toml);
            assertThat(handler.serializePretty(handler.parse(toml))).isEqualToNormalizingNewlines(toml);
        }

        @Test
        @DisplayName("keeps a decimal that is written like a long negative integer inside the mapper")
        void keepsDecimalLikeLongInteger() {
            final String toml = "a = -1234567890123456789.0000000000000000000000000000000000000000\n"
                    + "b = -1234567890123456789\n";

            assertThat(handler.serialize(handler.parse(toml))).isEqualToNormalizingNewlines(toml);
            assertThat(handler.serializePretty(handler.parse(toml))).isEqualToNormalizingNewlines(toml);
        }

        @Test
        @DisplayName("a decimal stays a decimal")
        void decimalStaysADecimal() {
            assertThat(handler.serialize(handler.parse("a = 1.0e1\nb = [5e0]\nc = 1E+5")))
                    .isEqualToNormalizingNewlines("a = 10.0\nb = [5.0]\nc = 1E+5\n");
        }

        @Test
        @DisplayName("a number that Java cannot hold is a parse error")
        void hugeExponentIsAParseError() {
            assertThatThrownBy(() -> handler.parse("n = 1e9999999999"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("Failed to parse TOML");
        }

        @Test
        @DisplayName("null is an error, never an empty string")
        void nullIsAnError() {
            final ObjectNode data = MAPPER.createObjectNode().putNull("a");

            assertThatThrownBy(() -> handler.serialize(data)).isInstanceOf(RuntimeException.class);
            assertThatThrownBy(() -> handler.serializePretty(data)).isInstanceOf(RuntimeException.class);
        }
    }
}
