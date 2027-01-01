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

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.yaml.snakeyaml.Yaml;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Unit tests for {@link YamlSnakeYamlFormatHandler}.
 *
 * @author Erik Pförtner
 * @since 0.5.0
 */
@DisplayName("YamlSnakeYamlFormatHandler")
class YamlSnakeYamlFormatHandlerTest {

    private YamlSnakeYamlFormatHandler handler;

    @BeforeEach
    void setUp() {
        this.handler = new YamlSnakeYamlFormatHandler();
    }

    @Nested
    @DisplayName("formatId()")
    class FormatId {

        @Test
        @DisplayName("returns 'yaml-snakeyaml'")
        void returnsCorrectId() {
            assertThat(handler.formatId()).isEqualTo("yaml-snakeyaml");
        }
    }

    @Nested
    @DisplayName("description()")
    class Description {

        @Test
        @DisplayName("returns non-empty description containing 'SnakeYAML'")
        void returnsDescription() {
            assertThat(handler.description()).isNotEmpty();
            assertThat(handler.description()).contains("SnakeYAML");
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
        @DisplayName("returns SnakeYamlOps.INSTANCE")
        void returnsSnakeYamlOps() {
            assertThat(handler.ops()).isSameAs(SnakeYamlOps.INSTANCE);
        }
    }

    @Nested
    @DisplayName("parse()")
    class Parse {

        @Test
        @Timeout(10)
        @DisplayName("a map key that is a list with aliases that refer to each other is refused at once")
        void keyWithNestedAliases() {
            final StringBuilder yaml = new StringBuilder("x:\n  a0: &a0 [")
                    .append(String.join(",", Collections.nCopies(1_000, "0"))).append("]\n");
            for (int i = 1; i <= 24; i++) {
                yaml.append("  a").append(i).append(": &a").append(i)
                        .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
            }
            yaml.append("y:\n  ? *a24\n  : 1\n");

            assertThatThrownBy(() -> handler.parse(yaml.toString()))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: A key of the map at line 28, column 3 is a list or map that"
                            + " holds an alias or an anchor");
        }

        @ParameterizedTest
        @ValueSource(strings = {"? [*a]\n: 1\n", "? {k: *a}\n: 1\n", "b: !!set {? [*a]}\n",
                "m: &m {? [*a] : 1}\nn: {<<: *m}\n", "? &k [1]\n: 1\n"})
        @DisplayName("a map key that is a list or map with an alias or an anchor is refused")
        void keyWithAlias(final String key) {
            assertThatThrownBy(() -> handler.parse("a: &a [1]\n" + key))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageEndingWith(" is a list or map that holds an alias or an anchor");
        }

        @Test
        @DisplayName("a map key that is a list without aliases is read")
        void keyWithoutAlias() {
            assertThat(handler.parse("a: &a 1\nb: {? [1, [2]] : x, *a : y}\n")).isEqualTo(
                    handler.parse("a: 1\nb: {\"[1, [2]]\": x, \"1\": y}\n"));
        }

        @Test
        @DisplayName("a key that occurs twice keeps its last value and logs nothing")
        void duplicateKeyLogsNothing() {
            final List<LogRecord> records = new ArrayList<>();
            final Handler collect = new Handler() {
                @Override
                public void publish(final LogRecord logRecord) {
                    records.add(logRecord);
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            };
            final Logger root = Logger.getLogger("");
            root.addHandler(collect);
            try {
                final Object parsed = handler.parse("version: 1\n\"KEY-4711\": a\n\"KEY-4711\": b\n");

                assertThat(((Map<?, ?>) parsed).get("KEY-4711")).isEqualTo("b");
            } finally {
                root.removeHandler(collect);
            }
            assertThat(records).isEmpty();
        }

        @Test
        @DisplayName("parses simple YAML object")
        @SuppressWarnings("unchecked")
        void parsesSimpleObject() {
            final String yaml = "name: test\nvalue: 42";

            final Object result = handler.parse(yaml);

            assertThat(result).isInstanceOf(Map.class);
            final Map<String, Object> map = (Map<String, Object>) result;
            assertThat(map.get("name")).isEqualTo("test");
            assertThat(map.get("value")).isEqualTo(42);
        }

        @Test
        @DisplayName("parses YAML array")
        @SuppressWarnings("unchecked")
        void parsesArray() {
            final String yaml = "- 1\n- 2\n- 3";

            final Object result = handler.parse(yaml);

            assertThat(result).isInstanceOf(List.class);
            final List<Object> list = (List<Object>) result;
            assertThat(list).hasSize(3);
            assertThat(list).containsExactly(1, 2, 3);
        }

        @Test
        @DisplayName("parses nested YAML")
        @SuppressWarnings("unchecked")
        void parsesNestedYaml() {
            final String yaml = "outer:\n  inner:\n    value: deep";

            final Object result = handler.parse(yaml);

            assertThat(result).isInstanceOf(Map.class);
            final Map<String, Object> map = (Map<String, Object>) result;
            final Map<String, Object> outer = (Map<String, Object>) map.get("outer");
            final Map<String, Object> inner = (Map<String, Object>) Objects.requireNonNull(outer, "outer").get("inner");
            assertThat(Objects.requireNonNull(inner, "inner").get("value")).isEqualTo("deep");
        }

        @Test
        @DisplayName("throws FormatParseException on invalid YAML")
        void throwsOnInvalidYaml() {
            final String invalidYaml = "key: [invalid";

            assertThatThrownBy(() -> handler.parse(invalidYaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("Failed to parse YAML");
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

        @ParameterizedTest(name = "U+{0}")
        @ValueSource(strings = {"2000", "3000", "1680", "00A0"})
        @DisplayName("a document that is only a space of Unicode is read, written and read again")
        void unicodeSpace(final String code) {
            final String space = String.valueOf((char) Integer.parseInt(code, 16));

            final Object parsed = handler.parse("'" + space + "'\n");

            assertThat(parsed).isEqualTo(space);
            assertThat(handler.parse(handler.serialize(parsed))).isEqualTo(space);
            assertThat(handler.parse(handler.serializePretty(parsed))).isEqualTo(space);
        }

        @Test
        @DisplayName("throws FormatParseException on YAML white space and a byte order mark only")
        void throwsOnYamlWhiteSpaceOnly() {
            assertThatThrownBy(() -> handler.parse("\uFEFF \r\n\t"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Cannot parse empty or whitespace-only content");
        }

        @Test
        @DisplayName("reads a marked whole number up to MAX_INTEGER_LENGTH characters and refuses a longer one")
        void markedIntegerLength() {
            final String most = "7".repeat(YamlSnakeYamlFormatHandler.MAX_INTEGER_LENGTH);

            assertThat(((Map<?, ?>) handler.parse("v: !!int " + most)).get("v")).hasToString(most);
            assertThatThrownBy(() -> handler.parse("v: !!int " + most + "7"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse YAML: A whole number has more than "
                            + YamlSnakeYamlFormatHandler.MAX_INTEGER_LENGTH + " characters (line 1, column ")
                    .hasMessageNotContaining("777");
        }

        @Test
        @DisplayName("reads a marked decimal up to MAX_DECIMAL_LENGTH characters")
        void markedDecimalAtTheLimit() {
            final String most = "7".repeat(9_998) + ".5";

            assertThat(YamlSnakeYamlFormatHandler.MAX_DECIMAL_LENGTH).isEqualTo(10_000);
            assertThat(((Map<?, ?>) handler.parse("v: !!float " + most)).get("v"))
                    .isInstanceOf(BigDecimal.class).hasToString(most);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"digits only, '', 10001, ''", "with a fraction, '', 9999, .5", "with an exponent, 1., 9997, e5",
            "with underscores, 1_, 9997, .5", "with a sign, -, 10000, ''"})
        @DisplayName("refuses a marked decimal with more than MAX_DECIMAL_LENGTH characters")
        void markedDecimalOverTheLimit(final String name, final String start, final int sevens, final String end) {
            final String number = start + "7".repeat(sevens) + end;

            assertThat(number).hasSize(10_001);
            assertThatThrownBy(() -> handler.parse("v: !!float " + number))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: A decimal has more than 10000 characters (line 1, column 4)");
        }

        @Test
        @DisplayName("reads a list with an empty value")
        void listWithNull() {
            final Object parsed = handler.parse("a: [1, ~, 2]");

            assertThat(((Map<?, ?>) parsed).get("a")).asList().hasSize(3).hasToString("[1, null, 2]");
            assertThat(handler.parse(handler.serialize(parsed))).hasToString(parsed.toString());
        }

        @Test
        @DisplayName("parses empty YAML object")
        void parsesEmptyObject() {
            final Object result = handler.parse("{}");
            assertThat(result).isInstanceOf(Map.class);
            assertThat((Map<?, ?>) result).isEmpty();
        }

        @Test
        @DisplayName("parses empty YAML array")
        void parsesEmptyArray() {
            final Object result = handler.parse("[]");
            assertThat(result).isInstanceOf(List.class);
            assertThat((List<?>) result).isEmpty();
        }

        @Test
        @DisplayName("parses YAML with boolean values")
        @SuppressWarnings("unchecked")
        void parsesBooleanValues() {
            final String yaml = "enabled: true\ndisabled: false";
            final Object result = handler.parse(yaml);
            final Map<String, Object> map = (Map<String, Object>) result;
            assertThat(map.get("enabled")).isEqualTo(true);
            assertThat(map.get("disabled")).isEqualTo(false);
        }

        @Test
        @DisplayName("parses YAML with null value")
        @SuppressWarnings("unchecked")
        void parsesNullValue() {
            final String yaml = "value: null\nother: ~";
            final Object result = handler.parse(yaml);
            final Map<String, Object> map = (Map<String, Object>) result;
            assertThat(map.get("value")).isSameAs(SnakeYamlOps.NULL);
            assertThat(map.get("other")).isSameAs(SnakeYamlOps.NULL);
        }

        @Test
        @DisplayName("parses YAML with multiline string")
        @SuppressWarnings("unchecked")
        void parsesMultilineString() {
            final String yaml = "description: |\n  This is a\n  multiline string";
            final Object result = handler.parse(yaml);
            final Map<String, Object> map = (Map<String, Object>) result;
            assertThat(map.get("description")).asString().contains("This is a");
            assertThat(map.get("description")).asString().contains("multiline string");
        }

        @Test
        @DisplayName("parses YAML with inline list")
        @SuppressWarnings("unchecked")
        void parsesInlineList() {
            final String yaml = "items: [a, b, c]";
            final Object result = handler.parse(yaml);
            final Map<String, Object> map = (Map<String, Object>) result;
            assertThat(map.get("items")).isInstanceOf(List.class);
            assertThat((List<String>) map.get("items")).containsExactly("a", "b", "c");
        }

        @Test
        @DisplayName("parses YAML with inline map")
        @SuppressWarnings("unchecked")
        void parsesInlineMap() {
            final String yaml = "config: {key: value, num: 42}";
            final Object result = handler.parse(yaml);
            final Map<String, Object> map = (Map<String, Object>) result;
            final Map<String, Object> config = Objects.requireNonNull((Map<String, Object>) map.get("config"), "config");
            assertThat(config.get("key")).isEqualTo("value");
            assertThat(config.get("num")).isEqualTo(42);
        }
    }

    @Nested
    @DisplayName("serialize()")
    class Serialize {

        @Test
        @DisplayName("serializes map to compact YAML string")
        void serializesToCompactString() {
            final Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", "test");
            map.put("value", 42);

            final String result = handler.serialize(map);

            assertThat(result).isNotEmpty();
            assertThat(result).contains("name");
            assertThat(result).contains("test");
            assertThat(result).contains("value");
            assertThat(result).contains("42");
        }

        @Test
        @DisplayName("serializes list to YAML")
        void serializesList() {
            final List<Integer> list = List.of(1, 2, 3);

            final String result = handler.serialize(list);

            assertThat(result).contains("1");
            assertThat(result).contains("2");
            assertThat(result).contains("3");
        }
    }

    @Nested
    @DisplayName("serializePretty()")
    class SerializePretty {

        @Test
        @DisplayName("serializes YAML with block style")
        void serializesWithBlockStyle() {
            final Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", "test");
            final Map<String, Object> nested = new LinkedHashMap<>();
            nested.put("key", "value");
            map.put("nested", nested);

            final String result = handler.serializePretty(map);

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
        @SuppressWarnings("unchecked")
        void roundTripPreservesData() {
            final String original = "name: test\nvalue: 42\nnested:\n  key: value";

            final Object parsed = handler.parse(original);
            final String serialized = handler.serializePretty(parsed);
            final Object reparsed = handler.parse(serialized);

            assertThat(reparsed).isInstanceOf(Map.class);
            final Map<String, Object> originalMap = (Map<String, Object>) parsed;
            final Map<String, Object> reparsedMap = (Map<String, Object>) reparsed;
            assertThat(reparsedMap.get("name")).isEqualTo(originalMap.get("name"));
            assertThat(reparsedMap.get("value")).isEqualTo(originalMap.get("value"));
        }
    }

    @Nested
    @DisplayName("Null values")
    class NullValues {

        @Test
        @DisplayName("a field with null can be renamed and stays null")
        void fieldWithNullCanBeRenamed() {
            final Dynamic<Object> data = new Dynamic<>(handler.ops(), handler.parse("name: Alex\nnick: null\n"));

            final Dynamic<Object> renamed = data.remove("nick").set("nickname", Objects.requireNonNull(data.get("nick"), "nick"));

            assertThat(handler.serializePretty(renamed.value())).isEqualTo("name: Alex\nnickname: null\n");
            assertThat(handler.serialize(renamed.value())).isEqualTo("{name: Alex, nickname: null}\n");
        }

        @Test
        @DisplayName("null in a list and in a nested map survives a round trip")
        void nestedNullSurvives() {
            final String yaml = "list:\n- 1\n- null\nmap:\n  a: null\n";

            assertThat(handler.serializePretty(handler.parse(yaml))).isEqualTo(yaml);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"tags: !!set {~, b}", "tags: !!set {b, ~, c}", "- !!set {? ~}",
            "outer: !!set {? [a, !!set {~, x}]}"})
        @DisplayName("a set with a null element is written in both forms and read back")
        void setWithNullIsWritten(final String yaml) {
            final Object parsed = handler.parse(yaml);

            assertAll(
                    () -> assertThat(handler.parse(handler.serializePretty(parsed))).isEqualTo(parsed),
                    () -> assertThat(handler.parse(handler.serialize(parsed))).isEqualTo(parsed));
        }

        @Test
        @DisplayName("a null element of a set is written as null")
        void nullElementOfASetIsWrittenAsNull() {
            final Object parsed = handler.parse("tags: !!set {~, b}");

            assertAll(
                    () -> assertThat(handler.serializePretty(parsed))
                            .isEqualTo("tags: !!set\n  null: null\n  b: null\n"),
                    () -> assertThat(handler.serialize(parsed)).isEqualTo("{tags: !!set {null: null, b: null}}\n"));
        }

        @Test
        @DisplayName("a document that is only null is written as null")
        void documentThatIsOnlyNullIsWritten() {
            assertAll(
                    () -> assertThat(handler.serialize(SnakeYamlOps.NULL)).isEqualTo("null\n"),
                    () -> assertThat(handler.serializePretty(SnakeYamlOps.NULL)).isEqualTo("null\n"));
        }

        @Test
        @DisplayName("a document without content is still an error")
        void documentWithoutContentIsAnError() {
            assertThatThrownBy(() -> handler.parse("# only a comment\n"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("YAML parsed to null");
        }

        @Test
        @DisplayName("two keys with the same text are a parse error")
        void sameKeyTwiceIsAParseError() {
            assertThatThrownBy(() -> handler.parse("1: a\n'1': b\n"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("entries 1 and 2");
        }
    }

    @Nested
    @DisplayName("Control characters")
    class ControlCharacters {

        @Test
        @DisplayName("text with a control character is written as escaped text and read back as the same text")
        void controlCharacterStaysText() {
            final Object data = handler.parse("prompt: \"\\e[31m>\"\nbell: \"\\x07\"\ndel: \"\\x7F\"\n");

            final String compact = handler.serialize(data);
            final String pretty = handler.serializePretty(data);

            assertThat(compact).isEqualTo("{prompt: \"\\e[31m>\", bell: \"\\a\", del: \"\\x7f\"}\n");
            assertThat(pretty).isEqualTo("prompt: \"\\e[31m>\"\nbell: \"\\a\"\ndel: \"\\x7f\"\n");
            assertThat(handler.parse(compact)).isEqualTo(data);
            assertThat(handler.parse(pretty)).isEqualTo(data);
        }
    }

    @Nested
    @DisplayName("Unicode line breaks")
    class UnicodeLineBreaks {

        @Test
        @DisplayName("U+0085, U+2028 and U+2029 in values and keys are written escaped and read back unchanged")
        void unicodeBreaksStay() {
            final Object data = handler.parse("a: \"nel\\Nnel\"\n\"b\\Nk\": \"x\\Ly\\Pz\"\nc: [\"\\N\"]\n");

            final String pretty = handler.serializePretty(data);

            assertThat(pretty).isEqualTo("a: \"nel\\Nnel\"\n? \"b\\Nk\"\n: \"x\\Ly\\Pz\"\nc:\n- \"\\N\"\n");
            assertThat(handler.parse(pretty)).isEqualTo(data);
            assertThat(handler.parse(handler.serialize(data))).isEqualTo(data);
        }

        @Test
        @DisplayName("a line feed still gives a literal block in the indented form")
        void lineFeedStaysLiteral() {
            assertThat(handler.serializePretty(handler.parse("d: \"line\\nbreak\"\n")))
                    .isEqualTo("d: |-\n  line\n  break\n");
        }
    }

    @Nested
    @DisplayName("Decimals")
    class Decimals {

        @ParameterizedTest
        @CsvSource({
                "1.0e+20000, 1.0E+20000",
                "1e+20000, 1.0E+20000",
                "-2.5e-400, -2.5E-400",
                "0.1000000000000000000001, 0.1000000000000000000001",
                "3.14159265358979323846264338327950288, 3.14159265358979323846264338327950288",
                "123456789012345678901234567890.5, 123456789012345678901234567890.5",
                "1_000.000_000_000_000_000_01, 1000.00000000000000001",
                "!!float 12345678901234567890123, 12345678901234567890123.0"})
        @DisplayName("a decimal that a double cannot hold keeps its value and is written with all its digits")
        void keepsDigits(@NotNull final String text, @NotNull final String written) {
            final Object data = handler.parse("n: " + text + "\n");

            assertThat(((Map<?, ?>) data).get("n")).isInstanceOfSatisfying(BigDecimal.class,
                    value -> assertThat(value).isEqualByComparingTo(written));
            assertThat(handler.serialize(data)).isEqualTo("{n: " + written + "}\n");
            assertThat(handler.serializePretty(data)).isEqualTo("n: " + written + "\n");
            assertThat(((Map<?, ?>) handler.parse(handler.serialize(data))).get("n"))
                    .isInstanceOfSatisfying(BigDecimal.class, value -> assertThat(value).isEqualByComparingTo(written));
            // Written as a plain number, so that every YAML reader takes it for a decimal and not for text
            assertThat(new Yaml().<Map<String, Object>>load(handler.serialize(data)).get("n"))
                    .isInstanceOf(Double.class);
        }

        @ParameterizedTest
        @CsvSource({
                "1.5, 1.5",
                "1.10, 1.1",
                "1e5, 100000.0",
                "+12.5, 12.5",
                ".5, 0.5",
                "-0.0, -0.0",
                "0.0e-9999999999, 0.0",
                "4.9e-324, 4.9E-324",
                "1.7976931348623157e308, 1.7976931348623157E308",
                "0.1, 0.1",
                "1:30.5, 90.5",
                ".inf, .inf",
                "-.Inf, -.inf",
                ".nan, .NaN",
                "!!float 10, 10.0"})
        @DisplayName("a decimal that a double holds is read as a double, as before")
        void ordinaryDecimalsStayDoubles(@NotNull final String text, @NotNull final String written) {
            final Object data = handler.parse("n: " + text + "\n");

            assertThat(((Map<?, ?>) data).get("n")).isInstanceOf(Double.class);
            assertThat(handler.serialize(data)).isEqualTo("{n: " + written + "}\n");
        }

        @ParameterizedTest
        @ValueSource(strings = {"1.0e-9999999999", "1.0e+9999999999", "!!float -5e9999999999"})
        @DisplayName("a decimal beyond the range of Java is a parse error, not infinity or zero")
        void outOfRangeIsAnError(@NotNull final String text) {
            assertThatThrownBy(() -> handler.parse("n: " + text + "\n"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse YAML: Decimal out of range: ");
        }

        @ParameterizedTest
        @CsvSource({"10, 10.0", "0, 0.0", "1E+20000, 1.0E+20000", "1.50, 1.50", "-1E-7, -1.0E-7"})
        @DisplayName("a BigDecimal made by a fix is written as a decimal that reads back as the same value")
        void bigDecimalOfAFixIsADecimal(@NotNull final String value, @NotNull final String written) {
            final Object data = SnakeYamlOps.INSTANCE.set(SnakeYamlOps.INSTANCE.emptyMap(), "n",
                    SnakeYamlOps.INSTANCE.createNumeric(new BigDecimal(value)));

            assertThat(handler.serialize(data)).isEqualTo("{n: " + written + "}\n");
            assertThat(((Map<?, ?>) handler.parse(handler.serialize(data))).get("n"))
                    .isInstanceOfSatisfying(Number.class,
                            number -> assertThat(new BigDecimal(number.toString())).isEqualByComparingTo(value));
        }
    }

    @Nested
    @DisplayName("Repeated values")
    class RepeatedValues {

        private static final int PLACES = 200_000;

        /**
         * Parses YAML with one value and a list of aliases to it, writes it in both styles and reads it back.
         */
        @SuppressWarnings("unchecked")
        private List<Object> writeAliases(final String value, final int places) {
            return writeAliases(value, places, 3);
        }

        /**
         * Parses YAML with one value and a list of aliases to it, writes it in both styles within the given multiple
         * of its size and reads it back.
         */
        @SuppressWarnings("unchecked")
        private List<Object> writeAliases(final String value, final int places, final int most) {
            final String yaml = "a: &a " + value + "\nb: [" + "*a, ".repeat(places) + "end]\n";

            final Object parsed = handler.parse(yaml);
            final String pretty = handler.serializePretty(parsed);
            final String compact = handler.serialize(parsed);

            assertThat(pretty.length()).as("pretty").isLessThan(most * yaml.length());
            assertThat(compact.length()).as("compact").isLessThan(most * yaml.length());
            final Map<String, Object> reparsed = (Map<String, Object>) handler.parse(pretty);
            final List<Object> list = (List<Object>) reparsed.get("b");
            assertThat(list).hasSize(places + 1).last().isEqualTo("end");
            assertThat(list.get(places - 1)).isEqualTo(reparsed.get("a"));
            return list;
        }

        @Test
        @DisplayName("a short text whose escapes make it long is written once and then referred to")
        void escapedTextAlias() {
            final String escaped = "\"" + "\\x01".repeat(7) + "\"";

            assertThat(writeAliases(escaped, PLACES).get(0)).isEqualTo("\u0001".repeat(7));
        }

        @Test
        @DisplayName("dates with the same time in many places are written once and then referred to")
        @SuppressWarnings("unchecked")
        void equalDates() {
            final List<Object> dates = new ArrayList<>();
            for (int i = 0; i < PLACES; i++) {
                dates.add(new Date(1_000_000_000_000L));
            }

            final String pretty = handler.serializePretty(dates);
            final String compact = handler.serialize(dates);

            assertThat(pretty.length()).as("pretty").isLessThan(12 * PLACES);
            assertThat(compact.length()).as("compact").isLessThan(12 * PLACES);
            assertThat((List<Object>) handler.parse(compact))
                    .hasSize(PLACES).containsOnly(new Date(1_000_000_000_000L));
        }

        @Test
        @DisplayName("a map that a fix put into many entries is written in full at each place, without aliases")
        @SuppressWarnings("unchecked")
        void sharedMapInManyEntries() {
            final Map<String, Object> defaults = new LinkedHashMap<>();
            defaults.put("x", 1);
            defaults.put("y", 2);
            final List<Object> entries = new ArrayList<>();
            for (int i = 0; i < 1_000; i++) {
                final Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", i);
                entry.put("pos", defaults);
                entries.add(entry);
            }

            for (final String written : List.of(handler.serialize(entries), handler.serializePretty(entries))) {
                assertThat(written).doesNotContain("&id", "*id");
                final List<Object> read = new Yaml().load(written); // Default limits: few aliases for maps
                assertThat(read).isEqualTo(entries);
            }
        }

        @Test
        @DisplayName("a long list behind 49 aliases is written once with an anchor, not in full at each place")
        void longListBehindManyAliases() {
            // In full, the text would have about 2,000,000 characters: more than MAX_REPEATED_OUTPUT and about 50
            // times the text with anchors
            final String yaml = "m: &m [" + String.join(",", Collections.nCopies(20_000, "0")) + "]\nr: ["
                    + String.join(", ", Collections.nCopies(49, "*m")) + "]\n";

            final Object parsed = handler.parse(yaml);
            final Object list = ((Map<?, ?>) parsed).get("m");

            assertThat(YamlSnakeYamlFormatHandler.anchored(parsed))
                    .anySatisfy(value -> assertThat(value).isSameAs(list));
            for (final String written : List.of(handler.serialize(parsed), handler.serializePretty(parsed))) {
                assertThat(written.length()).isLessThan(4 * yaml.length());
                assertThat(written).contains("&id", "*id");
                assertThat(handler.parse(written)).isEqualTo(parsed);
            }
        }

        @Test
        @DisplayName("the copy for the writer keeps a shared map as one object and holds null for null values")
        void copyForTheWriterKeepsSharing() {
            final Object parsed = handler.parse("d: &d {a: ~, b: [~, 1]}\ne: [*d, *d]\n");

            final Map<?, ?> copy = (Map<?, ?>) Objects.requireNonNull(YamlSnakeYamlFormatHandler.plainShared(parsed));

            final List<?> twice = (List<?>) copy.get("e");
            assertThat(twice.get(0)).isSameAs(twice.get(1)).isSameAs(copy.get("d"))
                    .isNotSameAs(((Map<?, ?>) parsed).get("d"));
            final Map<?, ?> d = (Map<?, ?>) copy.get("d");
            assertThat(d.containsKey("a")).isTrue();
            assertThat(d.get("a")).isNull();
            assertThat(new ArrayList<Object>((List<?>) d.get("b"))).containsExactly(null, 1);
            assertThat(YamlSnakeYamlFormatHandler.plainShared(SnakeYamlOps.NULL)).isNull();
        }

        @Test
        @DisplayName("one default map in 12,000 entries is written in full, and the handler reads the text back")
        void sharedDefaultsWrittenInFull() {
            // In full, the text has more than MAX_REPEATED_OUTPUT characters, but a few times the text with anchors,
            // and fewer than the code points that SnakeYAML reads by default
            final Map<String, Object> defaults = new LinkedHashMap<>();
            for (int i = 0; i < 10; i++) {
                defaults.put("field" + i, i);
            }
            final List<Object> entries = new ArrayList<>();
            for (int i = 0; i < 12_000; i++) {
                final Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", i);
                entry.put("pos", defaults);
                entries.add(entry);
            }
            final Map<String, Object> data = new LinkedHashMap<>();
            data.put("entries", entries);

            assertThat(YamlSnakeYamlFormatHandler.anchored(data)).isEmpty();
            for (final String written : List.of(handler.serialize(data), handler.serializePretty(data))) {
                assertThat(written.length()).isGreaterThan(YamlSnakeYamlFormatHandler.MAX_REPEATED_OUTPUT);
                assertThat(written).doesNotContain("&id", "*id");
                assertThat(handler.parse(written)).isEqualTo(data);
            }
        }

        @Test
        @DisplayName("lists behind aliases that refer to each other many times are written once with an anchor each")
        void nestedSharedLists() {
            final StringBuilder yaml = new StringBuilder("a0: &a0 [1, 2]\n");
            for (int i = 1; i <= 24; i++) { // 48 aliases, within the limit of the reader
                yaml.append("a").append(i).append(": &a").append(i)
                        .append(" [*a").append(i - 1).append(", *a").append(i - 1).append("]\n");
            }

            final Object parsed = handler.parse(yaml.toString());
            final String pretty = handler.serializePretty(parsed);
            final String compact = handler.serialize(parsed);

            assertThat(pretty.length()).as("pretty").isLessThan(4 * yaml.length());
            assertThat(compact.length()).as("compact").isLessThan(4 * yaml.length());
            assertThat(compact).contains("&id", "*id");
            final Map<?, ?> read = (Map<?, ?>) handler.parse(compact);
            final List<?> top = (List<?>) read.get("a24");
            assertThat(top.get(0)).isSameAs(top.get(1)).isSameAs(read.get("a23"));
        }

        @Test
        @DisplayName("a long text that an alias puts in many places is written once and then referred to")
        void longTextAlias() {
            final String text = "x".repeat(1_000);

            assertThat(writeAliases(text, PLACES).get(0)).isEqualTo(text);
        }

        @Test
        @DisplayName("a whole number with many digits that an alias puts in many places is written once")
        void longNumberAlias() {
            final String digits = "1" + "2".repeat(999);

            assertThat(writeAliases(digits, PLACES).get(0)).hasToString(digits);
        }

        @Test
        @DisplayName("a decimal with many digits that an alias puts in many places is written once")
        void longDecimalAlias() {
            final String digits = "1." + "2".repeat(999);

            assertThat(writeAliases(digits, PLACES).get(0)).isInstanceOfSatisfying(BigDecimal.class,
                    number -> assertThat(number).isEqualByComparingTo(new BigDecimal(digits)));
        }

        @Test
        @DisplayName("a binary value that an alias puts in many places is written once and then referred to")
        void binaryAlias() {
            final byte[] bytes = new byte[100_000];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) i;
            }

            final Object first = writeAliases("!!binary " + Base64.getEncoder().encodeToString(bytes), 3_000).get(0);

            assertThat((byte[]) first).isEqualTo(bytes);
        }

        @Test
        @DisplayName("short values, and equal texts that are different objects, are written in full at each place")
        void shortAndDistinctValues() {
            final Map<String, Object> data = new LinkedHashMap<>();
            final String shortText = "y".repeat(YamlSnakeYamlFormatHandler.MIN_SHARED_LENGTH - 1);
            final Long number = 1234567L;
            data.put("short", List.of(shortText, shortText, number, number));
            data.put("equal", List.of("z".repeat(100), new String("z".repeat(100))));

            final String written = handler.serialize(data);

            assertThat(written).doesNotContain("&").doesNotContain("*");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"yyyyyyyy", "abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyzabcdefghijk",
            "3138550867693340381917894711603833208051177722232017256447", "1234567890123", "12345678",
            "1.2345678901234567e+300"})
        @DisplayName("a value of any kind that an alias puts in very many places stays within a small multiple")
        void shortValueAlias(final String value) {
            final List<Object> list = writeAliases(value, PLACES, 5);

            assertThat(list.get(0)).hasToString(String.valueOf(handler.parse(value)));
        }

        @Test
        @DisplayName("a text that a migration writes into many entries is written in full at each place")
        void migratedTextWithoutAnchors() {
            final String note = "Imported from the old system, please check the values of this entry by hand.";
            final List<Object> entries = new ArrayList<>();
            for (int i = 0; i < 10_000; i++) {
                final Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", i);
                entry.put("note", note);
                entries.add(entry);
            }

            final String written = handler.serializePretty(entries);

            assertThat(written).doesNotContain("&id").doesNotContain("*id");
            assertThat(new YamlJacksonFormatHandler().parse(written).get(9_999).get("note").asText()).isEqualTo(note);
        }

        @Test
        @DisplayName("keys that a migration writes into many entries are written in full")
        void repeatedKeys() {
            final String key = "renamedField";
            final String longKey = "k".repeat(YamlSnakeYamlFormatHandler.MIN_SHARED_KEY_LENGTH);
            final List<Object> entries = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                final Map<String, Object> entry = new LinkedHashMap<>();
                entry.put(key, i);
                entry.put(longKey, i);
                entries.add(entry);
            }

            final String written = handler.serializePretty(entries);

            assertThat(written.split(key, -1)).hasSize(4);
            assertThat(written.split(longKey, -1)).hasSize(4);
            assertThat(written).doesNotContain("&id").doesNotContain("*id");
            assertThat(handler.parse(written)).isEqualTo(entries);
        }
    }

    @Nested
    @DisplayName("Keys and set elements with the same hash code that Java cannot order")
    class MixedKeys {

        /**
         * Writes {@code texts} keys made of "Aa" and "BB", which all have the same hash code, and {@code numbers}
         * whole numbers whose {@code Long.hashCode} is that hash code too, each line from the pattern with the key in
         * place of {@code #}.
         */
        @NotNull
        private static String colliding(@NotNull final String pattern, final int texts, final int numbers) {
            final int bits = 16;
            final int hash = collidingText(0, bits).hashCode();
            final StringBuilder yaml = new StringBuilder();
            for (int i = 0; i < Math.max(texts, numbers); i++) {
                if (i < texts) {
                    yaml.append(pattern.replace("#", collidingText(i, bits)));
                }
                if (i < numbers) {
                    final long high = 0x10000000L + i;
                    final long number = high << 32 | ((hash ^ (int) high) & 0xFFFFFFFFL);
                    yaml.append(pattern.replace("#", Long.toString(number)));
                }
            }
            return yaml.toString();
        }

        @NotNull
        private static String collidingText(final int index, final int bits) {
            final StringBuilder text = new StringBuilder();
            for (int bit = 0; bit < bits; bit++) {
                text.append((index >> bit & 1) == 0 ? "Aa" : "BB");
            }
            return text.toString();
        }

        @Test
        @DisplayName("the keys of the helper have the hash codes that the tests need")
        void helperKeysCollide() {
            final Map<?, ?> parsed = (Map<?, ?>) new Yaml().load(colliding("#: 1\n", 3, 3));

            assertThat(parsed.keySet()).extracting(Object::hashCode).containsOnly(2_067_858_432);
            assertThat(parsed.keySet()).extracting(key -> key.getClass().getSimpleName())
                    .containsExactly("String", "Long", "String", "Long", "String", "Long");
        }

        @Test
        @DisplayName("reads a map with 100 keys of two types and one hash code")
        void mapAtTheLimit() {
            final Object parsed = handler.parse("m:\n" + colliding("  #: 1\n", 50, 50));

            assertThat(YamlSnakeYamlFormatHandler.MAX_MIXED_KEYS).isEqualTo(100);
            assertThat(((Map<?, ?>) parsed).get("m")).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(100);
        }

        @Test
        @DisplayName("refuses a map with 101 keys of two types and one hash code, and names where it starts")
        void mapBeyondTheLimit() {
            assertThatThrownBy(() -> handler.parse("m:\n" + colliding("  #: 1\n", 51, 50)))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The map at line 2, column 3 has more than 100 keys with the same"
                            + " hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("refuses a set with 101 elements of two types and one hash code")
        void setBeyondTheLimit() {
            assertThatThrownBy(() -> handler.parse("s: !!set\n" + colliding("  ? #\n", 50, 51)))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The set at line 1, column 4 has more than 100 elements with the"
                            + " same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("counts the keys that a merge key brings into a map")
        void mergedKeysCount() {
            final String yaml = "base: &base\n" + colliding("  #: 1\n", 0, 60) + "m:\n  <<: *base\n"
                    + colliding("  #: 1\n", 60, 0);

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The map at line 63, column 3 has more than 100 keys with the"
                            + " same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("refuses a large map of texts and numbers with one hash code at once")
        @Timeout(10)
        void largeMapIsRefusedAtOnce() {
            final String yaml = "dataVersion: 1\nm:\n" + colliding("  #: 1\n", 20_000, 20_000);

            assertThatThrownBy(() -> handler.parse(yaml)).isInstanceOf(FormatParseException.class)
                    .hasMessageEndingWith("has more than 100 keys with the same hash code that Java cannot keep apart"
                            + " quickly");
        }

        @Test
        @DisplayName("refuses a map with 101 keys that are lists of one hash code, which Java cannot order")
        void listKeysWithoutOrder() {
            final Object atTheLimit = handler.parse(colliding("? [#]\n: 1\n", 100, 0));

            assertThat(atTheLimit).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(100);
            assertThatThrownBy(() -> handler.parse(colliding("? [#]\n: 1\n", 101, 0)))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The map at line 1, column 1 has more than 100 keys with the"
                            + " same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("reads many keys of one type with one hash code, and many pairs of types with their own hash code")
        void oneTypeOrPairsAreRead() {
            final StringBuilder pairs = new StringBuilder("p:\n");
            for (int i = 0; i < 2_000; i++) { // "k<i>" and the number of its hash code
                pairs.append("  k").append(i).append(": 1\n  ").append(("k" + i).hashCode()).append(": 2\n");
            }

            final Object texts = handler.parse("m:\n" + colliding("  #: 1\n", 5_000, 0));
            final Object mixed = handler.parse(pairs.toString());

            assertThat(((Map<?, ?>) texts).get("m")).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(5_000);
            assertThat(((Map<?, ?>) mixed).get("p")).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(4_000);
        }
    }

    @Nested
    @DisplayName("Lists, maps and sets as keys of maps and elements of sets")
    class CollectionKeys {

        /**
         * Writes entries for the numbers from {@code first} to {@code last}, each from the pattern with its number in
         * place of {@code #}.
         */
        @NotNull
        private static String entries(@NotNull final String pattern, final int first, final int last) {
            final StringBuilder yaml = new StringBuilder();
            for (int i = first; i <= last; i++) {
                yaml.append(pattern.replace("#", Integer.toString(i)));
            }
            return yaml.toString();
        }

        @Test
        @DisplayName("reads keys that are lists with 1,000 values together, the lists included")
        void listKeysAtTheLimit() {
            final Object parsed = handler.parse(entries("? [k#]\n: #\n", 1, 500));

            assertThat(YamlSnakeYamlFormatHandler.MAX_KEY_COLLECTION_VALUES).isEqualTo(1_000);
            assertThat(parsed).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(500)
                    .containsEntry("[k1]", 1).containsEntry("[k500]", 500);
        }

        @Test
        @DisplayName("reads elements of a set that are lists with 1,000 values together")
        void setElementsAtTheLimit() {
            final Object parsed = handler.parse("s: !!set\n" + entries("  ? [k#]\n", 1, 500));

            assertThat(((Map<?, ?>) parsed).get("s")).asInstanceOf(InstanceOfAssertFactories.COLLECTION).hasSize(500);
        }

        @Test
        @DisplayName("reads one key that is a list of 999 values")
        void oneLongKeyAtTheLimit() {
            final Object parsed = handler.parse("? [" + entries("#, ", 1, 998) + "999]\n: x\n");

            assertThat(parsed).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(1).containsValue("x");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
            "keys that are lists           | ''         | '? [k#]\n: #\n'       | 501",
            "keys that are maps            | ''         | '? {k#: 1}\n: #\n'    | 334",
            "keys that are sets            | ''         | '? !!set {k#}\n: #\n' | 334",
            "keys that are lists of lists  | ''         | '? [[k#]]\n: #\n'     | 334",
            "elements of a set             | 's: !!set\n' | '  ? [k#]\n'        | 501",
            "keys in an ordered map        | '!!omap\n'   | '- ? [k#]\n  : #\n' | 501",
            "keys of many maps             | ''         | 'm#:\n  ? [k]\n  : #\n' | 501",
            "keys within a key             | ''         | '? {[k#]: {[j#]: 1}}\n: #\n' | 143",
            "empty lists in several maps   | ''         | 'm#: {[]: 1}\n'        | 1001"})
        @DisplayName("refuses more than 1,000 values in keys and elements that are lists, maps or sets")
        void refusesMoreThanTheLimit(final String name, final String start, final String pattern, final int count) {
            final String yaml = start + entries(pattern, 1, count);

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse YAML: The keys of maps and the elements of sets that are"
                            + " lists, maps or sets hold more than 1000 values (reached at line ")
                    .hasMessageNotContaining("k1");
        }

        @Test
        @DisplayName("refuses one key that is a list of 1,000 values and names where the limit was passed")
        void refusesOneLongKey() {
            assertThatThrownBy(() -> handler.parse("? [" + entries("#, ", 1, 999) + "1000]\n: x\n"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The keys of maps and the elements of sets that are lists, maps"
                            + " or sets hold more than 1000 values (reached at line 1, column 4)");
        }

        @Test
        @DisplayName("keeps keys that are lists with equal hash codes apart")
        void keysWithEqualHashCodes() {
            final StringBuilder yaml = new StringBuilder();
            for (int i = 0; i < 64; i++) { // "Aa" and "BB" have the same hash code, so all these lists have it
                yaml.append("? [");
                for (int bit = 0; bit < 6; bit++) {
                    yaml.append((i >> bit & 1) == 0 ? "Aa" : "BB").append(bit < 5 ? ", " : "]\n: " + i + "\n");
                }
            }

            final Object parsed = handler.parse(yaml.toString());

            assertThat(parsed).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(64)
                    .containsEntry("[Aa, Aa, Aa, Aa, Aa, Aa]", 0).containsEntry("[BB, BB, BB, BB, BB, BB]", 63);
        }

        @Test
        @DisplayName("does not count keys and elements that are texts or numbers")
        void scalarKeysAreNotCounted() {
            final Object parsed = handler.parse("m:\n" + entries("  k#: #\n", 1, 2_000) + "s: !!set\n"
                    + entries("  ? #\n", 1, 2_000));

            assertThat(((Map<?, ?>) parsed).get("m")).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(2_000);
        }
    }

    @Nested
    @DisplayName("Aliases of lists and maps in the written text")
    class WrittenAliases {

        /**
         * Returns a map with the given number of entries that all hold one list of the given number of numbers.
         */
        @NotNull
        private static Map<String, Object> sharedList(final int numbers, final int places) {
            return sharedList(numbers, places, 1_234_567);
        }

        /**
         * Returns a map with the given number of entries that all hold one list of the given number.
         */
        @NotNull
        private static Map<String, Object> sharedList(final int numbers, final int places, final int number) {
            final List<Object> shared = new ArrayList<>(Collections.nCopies(numbers, number));
            final Map<String, Object> data = new LinkedHashMap<>();
            for (int i = 1; i <= places; i++) {
                data.put("e" + i, shared);
            }
            return data;
        }

        private static int count(@NotNull final String text, @NotNull final String part) {
            return text.split(java.util.regex.Pattern.quote(part), -1).length - 1;
        }

        @Test
        @DisplayName("a file with 20 merge keys of a map with long lists is written so that it is read back")
        void mergedDefaultsAreReadBack() {
            final StringBuilder yaml = new StringBuilder("dataVersion: 1\ndefaults: &defaults\n");
            for (int list = 0; list < 10; list++) {
                yaml.append("  k").append(list).append(": [").append("1000000, ".repeat(700)).append("1000000]\n");
            }
            for (int job = 0; job < 20; job++) {
                yaml.append("job").append(job).append(":\n  <<: *defaults\n  own: ").append(job).append('\n');
            }
            final Object parsed = handler.parse(yaml.toString());

            final String pretty = handler.serialize(parsed, yaml.toString(), true);
            final String compact = handler.serialize(parsed, yaml.toString(), false);

            assertAll(
                    () -> assertThat(count(pretty, "*id")).as("aliases, indented").isZero(),
                    () -> assertThat(count(compact, "*id")).as("aliases, compact").isZero(),
                    () -> assertThat(handler.parse(pretty)).isEqualTo(parsed),
                    () -> assertThat(handler.parse(compact)).isEqualTo(parsed));
        }

        @Test
        @DisplayName("a list in 51 places is written once with an anchor and 50 aliases, and is read back")
        void fiftyAliasesAreWritten() {
            final Map<String, Object> data = sharedList(8_000, 51);

            final String written = handler.serialize(data);

            assertThat(YamlSnakeYamlFormatHandler.MAX_COLLECTION_ALIASES).isEqualTo(50);
            assertThat(count(written, "&id001")).isEqualTo(1);
            assertThat(count(written, "*id001")).isEqualTo(50);
            assertThat(handler.parse(written)).isEqualTo(data);
        }

        @Test
        @DisplayName("a list in 60 places that would need 59 aliases is written in full and read back")
        void moreAliasesAreWrittenInFull() {
            final Map<String, Object> data = sharedList(2_000, 60);

            for (final String written : List.of(handler.serialize(data), handler.serializePretty(data))) {
                assertThat(count(written, "*id")).isZero();
                assertThat(count(written, "1234567")).isEqualTo(120_000);
                assertThat(handler.parse(written)).isEqualTo(data);
            }
        }

        @Test
        @DisplayName("a short map and a short list behind aliases are written in full at each place, as before")
        void shortSharedValuesKeepTheirText() {
            final Object parsed = handler.parse("d: &d {x: 1, y: [a, b]}\nl: &l [1, 2]\ne: [*d, *l]\nf: *d\ng: *l\n");

            assertThat(handler.serializePretty(parsed)).isEqualTo("d:\n  x: 1\n  y:\n  - a\n  - b\nl:\n- 1\n- 2\n"
                    + "e:\n- x: 1\n  y:\n  - a\n  - b\n- - 1\n  - 2\nf:\n  x: 1\n  y:\n  - a\n  - b\ng:\n- 1\n- 2\n");
            // The compact text is wrapped after 80 columns
            assertThat(handler.serialize(parsed)).isEqualTo("{d: {x: 1, y: [a, b]}, l: [1, 2],"
                    + " e: [{x: 1, y: [a, b]}, [1, 2]], f: {x: 1, y: [a,\n      b]}, g: [1, 2]}\n");
        }

        @Test
        @DisplayName("a list in two places that adds 1,048,576 characters is written in full, as shorter ones are")
        void sharingThatAddsTheLimitIsWrittenInFull() {
            // Each 0 counts with 3 characters and the alias that is not written with 8: 3 * 349,528 - 8 = 1,048,576
            final Map<String, Object> data = sharedList(349_528, 2, 0);

            final String written = handler.serialize(data);

            assertThat(YamlSnakeYamlFormatHandler.MAX_REPEATED_OUTPUT).isEqualTo(1_048_576);
            assertThat(YamlSnakeYamlFormatHandler.anchored(data)).isEmpty();
            assertThat(count(written, "&id")).isZero();
            assertThat(count(written, "0")).isEqualTo(699_056);
        }

        @Test
        @DisplayName("a list in two places that adds more than 1,048,576 characters is written once with an anchor")
        void sharingThatAddsMoreIsWrittenWithAnAnchor() {
            final Map<String, Object> data = sharedList(349_529, 2, 0);

            final String written = handler.serialize(data);

            assertThat(count(written, "&id001")).isEqualTo(1);
            assertThat(count(written, "*id001")).isEqualTo(1);
            assertThat(written.length()).isLessThan(1_500_000);
            assertThat(handler.parse(written)).isEqualTo(data);
        }

        @Test
        @DisplayName("a long list behind 12 aliases is written once with an anchor, in a text as long as the file")
        void longListBehindAFewAliases() {
            final StringBuilder yaml = new StringBuilder("m: &m [");
            yaml.append(String.join(",", Collections.nCopies(40_000, "0"))).append("]\n");
            for (int i = 1; i <= 12; i++) {
                yaml.append('r').append(i).append(": *m\n");
            }
            final Object parsed = handler.parse(yaml.toString());

            for (final String written : List.of(handler.serialize(parsed), handler.serializePretty(parsed))) {
                assertThat(count(written, "*id001")).isEqualTo(12);
                assertThat(written.length()).isLessThan(2 * yaml.length());
                assertThat(handler.parse(written)).isEqualTo(parsed);
            }
        }

        @Test
        @DisplayName("an indented text just within the length that the reader accepts is written and read back")
        void indentedTextAtTheLengthOfTheReader() {
            // 60 lists of 5,242 lines "- 1234567" and 60 lines for the keys: 3,145,200 + 291 characters
            final Map<String, Object> data = sharedList(5_242, 60);

            final String written = handler.serializePretty(data);

            assertThat(written).hasSize(3_145_491);
            assertThat(count(written, "*id")).isZero();
            assertThat(handler.parse(written)).isEqualTo(data);
        }

        @Test
        @DisplayName("an indented text that would be longer than the reader accepts is refused, the compact one is not")
        void refusesIndentedTextBeyondTheLengthOfTheReader() {
            // 600 characters more: 3,146,091, although the handler counts fewer before it writes
            final Map<String, Object> data = sharedList(5_243, 60);

            assertThatThrownBy(() -> handler.serializePretty(data))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("The lists and maps that occur in several places need 59 aliases, more than the 50"
                            + " that a YAML reader accepts by default, and written in full at each place the text"
                            + " has more than 3145728 characters");
            assertThat(handler.parse(handler.serialize(data))).isEqualTo(data);
        }

        /**
         * Puts data below three maps, so that each line of its lists is indented by six spaces.
         */
        @NotNull
        private static Map<String, Object> nested(@NotNull final Map<String, Object> data) {
            return Map.of("a", Map.of("b", Map.of("c", data)));
        }

        @Test
        @DisplayName("a list in two places whose indented text would be longer than the reader accepts gets an anchor")
        void indentationBeyondTheLengthOfTheReaderWithFewAliases() {
            // In full: 400,000 lines "      - 0" of 10 characters, although the handler counts 3 for each 0
            final Map<String, Object> data = nested(sharedList(200_000, 2, 0));

            final String pretty = handler.serializePretty(data);

            assertThat(YamlSnakeYamlFormatHandler.anchored(data)).isEmpty();
            assertThat(count(pretty, "*id001")).isEqualTo(1);
            assertThat(pretty).hasSize(2_000_049);
            assertThat(handler.parse(pretty)).isEqualTo(data);
            assertThat(count(handler.serialize(data), "*id")).isZero();
        }

        @Test
        @DisplayName("a list in 60 places whose indented text would be longer than the reader accepts is refused")
        void indentationBeyondTheLengthOfTheReaderWithManyAliases() {
            // In full: 355,560 lines "      - 0" of 10 characters, although the handler counts 3 for each 0
            final Map<String, Object> data = nested(sharedList(5_926, 60, 0));

            assertThat(YamlSnakeYamlFormatHandler.anchored(data)).isEmpty();
            assertThatThrownBy(() -> handler.serializePretty(data))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("The lists and maps that occur in several places need 59 aliases, more than the 50"
                            + " that a YAML reader accepts by default, and written in full at each place the text"
                            + " has more than 3145728 characters");
            assertThat(handler.parse(handler.serialize(data))).isEqualTo(data);
        }

        @Test
        @DisplayName("a list in 52 places that is too long to be written in full is refused with the limits")
        void refusesWhatFitsNeitherWay() {
            final Map<String, Object> data = sharedList(8_000, 52);

            assertThat(YamlSnakeYamlFormatHandler.MAX_FULL_OUTPUT).isEqualTo(3_145_728);
            assertThatThrownBy(() -> handler.serializePretty(data))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("The lists and maps that occur in several places need 51 aliases, more than the 50"
                            + " that a YAML reader accepts by default, and written in full at each place the text"
                            + " has more than 3145728 characters");
        }
    }

    @Nested
    @DisplayName("Merge keys")
    class MergeKeys {

        /**
         * Writes a document with a map {@code a} of the given number of entries, a list {@code pad} of the given
         * number of zeros, and maps {@code m1}, {@code m2} and so on that merge {@code a} with the given merge key.
         * Without the entries that the merges bring in, the document holds the entries of {@code a}, the zeros, and
         * one entry of the document for {@code a}, {@code pad} and each merging map.
         */
        @NotNull
        private static String merging(final int entries, final int zeros, final int merges,
                                      @NotNull final String mergeKey) {
            final StringBuilder yaml = new StringBuilder("a: &a {");
            for (int i = 1; i <= entries; i++) {
                yaml.append('k').append(i).append(i < entries ? ": 1, " : ": 1}\n");
            }
            yaml.append("pad: [").append("0, ".repeat(zeros - 1)).append("0]\n");
            for (int i = 1; i <= merges; i++) {
                yaml.append('m').append(i).append(": {").append(mergeKey).append("}\n");
            }
            return yaml.toString();
        }

        @Test
        @DisplayName("reads a small file with merge keys as before")
        void smallFile() {
            final Object parsed = handler.parse("""
                    base: &base {a: 1, b: 2}
                    one: {<<: *base, c: 3}
                    two: {<<: *base, a: 9}
                    three: {<<: [*base, {d: 4}], e: 5}
                    four:
                      <<: {f: 6}
                    """);

            assertThat(parsed).hasToString("{base={a=1, b=2}, one={a=1, b=2, c=3}, two={a=9, b=2},"
                    + " three={a=1, b=2, d=4, e=5}, four={f=6}}");
            assertThat(handler.serializePretty(parsed)).isEqualTo("""
                    base:
                      a: 1
                      b: 2
                    one:
                      a: 1
                      b: 2
                      c: 3
                    two:
                      a: 9
                      b: 2
                    three:
                      a: 1
                      b: 2
                      d: 4
                      e: 5
                    four:
                      f: 6
                    """);
        }

        @Test
        @DisplayName("reads merges that bring in 262,144 entries, however few the document holds without them")
        void mergedEntriesAtTheLimit() {
            final Object parsed = handler.parse(merging(8_192, 1, 32, "<<: *a"));

            assertThat(YamlSnakeYamlFormatHandler.MAX_MERGED_ENTRIES).isEqualTo(262_144);
            assertThat(parsed).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(34)
                    .extractingByKey("m32").asInstanceOf(InstanceOfAssertFactories.MAP)
                    .hasSize(8_192).containsEntry("k8192", 1);
        }

        @Test
        @DisplayName("refuses merges that bring in more than 262,144 entries and more than twice the document")
        void refusesMoreMergedEntries() {
            final String yaml = merging(8_193, 1, 32, "<<: *a");

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The merge keys of the document bring in more than 262144"
                            + " entries and more than 2 times the 8228 entries that it holds without them");
        }

        @Test
        @DisplayName("counts each map of a merge key with a list of maps")
        void refusesMoreMergedEntriesOfLists() {
            final String yaml = merging(8_193, 1, 16, "<<: [*a, *a]");

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The merge keys of the document bring in more than 262144"
                            + " entries and more than 2 times the 8212 entries that it holds without them");
        }

        @Test
        @DisplayName("reads merges that bring in more than 262,144 entries, but not more than twice the document")
        void mergedEntriesAtTwiceTheDocument() {
            // The document holds 8,192 + 126,941 + 35 = 135,168 entries, the merges bring in 33 * 8,192 = 270,336
            final Object parsed = handler.parse(merging(8_192, 126_941, 33, "<<: *a"));

            assertThat(YamlSnakeYamlFormatHandler.MAX_MERGE_GROWTH).isEqualTo(2);
            assertThat(parsed).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(35)
                    .extractingByKey("m33").asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(8_192);
        }

        @Test
        @DisplayName("refuses merges that bring in more than 262,144 entries and one more than twice the document")
        void refusesMoreThanTwiceTheDocument() {
            final String yaml = merging(8_192, 126_940, 33, "<<: *a");

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: The merge keys of the document bring in more than 262144"
                            + " entries and more than 2 times the 135167 entries that it holds without them");
        }
    }

    @Nested
    @DisplayName("Byte order mark")
    class ByteOrderMark {

        @Test
        @DisplayName("a key that starts with U+FEFF at the start of the document keeps it")
        void leadingKeyKeepsIt() {
            final Object data = handler.parse("---\n\uFEFFbom: 1\nb: 2\n");

            final String pretty = handler.serializePretty(data);

            assertThat(pretty).isEqualTo("---\n\uFEFFbom: 1\nb: 2\n");
            assertThat(handler.parse(pretty)).isEqualTo(data);
            assertThat(handler.parse(handler.serialize(data))).isEqualTo(data);
        }

        @Test
        @DisplayName("a document that is text starting with U+FEFF keeps it")
        void leadingTextKeepsIt() {
            final Object data = handler.parse("---\n\"\\uFEFFx\"\n");

            assertThat(handler.serialize(data)).isEqualTo("---\n\uFEFFx\n");
            assertThat(handler.parse(handler.serialize(data))).isEqualTo("\uFEFFx");
        }

        @Test
        @DisplayName("a byte order mark in front of the document is no data")
        void markInFrontIsNoData() {
            assertThat(handler.serializePretty(handler.parse("\uFEFFa: 1\n"))).isEqualTo("a: 1\n");
        }
    }
}
