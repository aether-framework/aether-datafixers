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

import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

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
            final Map<String, Object> inner = (Map<String, Object>) outer.get("inner");
            assertThat(inner.get("value")).isEqualTo("deep");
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
            assertThat(map.get("value")).isNull();
            assertThat(map.get("other")).isNull();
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
            final Map<String, Object> config = (Map<String, Object>) map.get("config");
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

    /**
     * A bean whose text must not be built.
     */
    public static final class NoText {

        public int getValue() {
            return 1;
        }

        @Override
        public String toString() {
            throw new AssertionError("toString was called");
        }
    }

    @Nested
    @DisplayName("Repeated values")
    class RepeatedValues {

        @Test
        @DisplayName("a long text that an alias puts in many places is written once and then referred to")
        @SuppressWarnings("unchecked")
        void longTextAlias() {
            final String text = "x".repeat(1000);
            final String yaml = "a: &a " + text + "\nb: [" + "*a, ".repeat(200_000) + "end]\n";

            final Object parsed = handler.parse(yaml);
            final String pretty = handler.serializePretty(parsed);
            final String compact = handler.serialize(parsed);

            assertThat(pretty.length()).isLessThan(3 * yaml.length());
            assertThat(compact.length()).isLessThan(3 * yaml.length());
            final Map<String, Object> reparsed = (Map<String, Object>) handler.parse(pretty);
            assertThat(reparsed.get("a")).isEqualTo(text);
            final List<Object> list = (List<Object>) reparsed.get("b");
            assertThat(list).hasSize(200_001).first().isEqualTo(text);
            assertThat(list.get(199_999)).isEqualTo(text);
            assertThat(list.get(200_000)).isEqualTo("end");
        }

        @Test
        @DisplayName("a binary value that an alias puts in many places is written once and then referred to")
        @SuppressWarnings("unchecked")
        void binaryAlias() {
            final byte[] bytes = new byte[100_000];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) i;
            }
            final String yaml = "a: &a !!binary " + java.util.Base64.getEncoder().encodeToString(bytes)
                    + "\nb: [" + "*a, ".repeat(3000) + "1]\n";

            final String written = handler.serializePretty(handler.parse(yaml));

            assertThat(written.length()).isLessThan(2 * yaml.length());
            final List<Object> list = (List<Object>) ((Map<String, Object>) handler.parse(written)).get("b");
            assertThat(list).hasSize(3001);
            assertThat((byte[]) list.get(2999)).isEqualTo(bytes);
        }

        @Test
        @DisplayName("a long integer that an alias puts in many places is written once and then referred to")
        @SuppressWarnings("unchecked")
        void longIntegerAlias() {
            final String digits = "1" + "0123456789".repeat(100).substring(1);
            final String yaml = "a: &a " + digits + "\nb: [" + "*a, ".repeat(200_000) + "1]\n";

            final Object parsed = handler.parse(yaml);
            final String pretty = handler.serializePretty(parsed);
            final String compact = handler.serialize(parsed);

            assertThat(pretty.length()).isLessThan(3 * yaml.length());
            assertThat(compact.length()).isLessThan(3 * yaml.length());
            final List<Object> list = (List<Object>) ((Map<String, Object>) handler.parse(compact)).get("b");
            assertThat(list).hasSize(200_001);
            assertThat(list.get(199_999)).isEqualTo(new java.math.BigInteger(digits));
        }

        @Test
        @DisplayName("every kind of value in 200000 places, also inside a key, is written within a small multiple of "
                + "its short values")
        void everyKindInManyPlaces() {
            final Object[] kinds = {"x".repeat(1000), new java.math.BigInteger("9".repeat(1000)),
                    new java.math.BigDecimal("9".repeat(1000) + ".5"), new byte[1000], new java.util.Date(0), 1.5e300,
                    Long.MAX_VALUE, 7, Boolean.TRUE};
            for (final Object kind : kinds) {
                final Map<Object, Object> data = new LinkedHashMap<>();
                final List<Object> places = java.util.Collections.nCopies(200_000, kind);
                data.put("values", places);
                data.put(java.util.Collections.singletonList(new java.util.ArrayList<>(places)), "in a key");

                final String written = handler.serialize(data);

                assertThat(written.length()).as("%s", kind.getClass()).isLessThan(200_000 * 2 * 40);
            }
        }

        @Test
        @DisplayName("a literal that a fix writes into many entries is written in full at each place")
        void literalInManyEntries() {
            final String note = "Imported from the old system; check the address before the next delivery.";
            final List<Object> items = new java.util.ArrayList<>();
            for (int i = 0; i < 10_000; i++) {
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", i);
                item.put("note", note);
                items.add(item);
            }

            assertThat(handler.serialize(items)).doesNotContain("&").doesNotContain("*");
            assertThat(handler.serializePretty(items)).doesNotContain("&").doesNotContain("*");
        }

        @Test
        @DisplayName("values are shared only once their further places would repeat more than the limit")
        void threshold() {
            final String text = "t".repeat(10_000);
            final long perPlace = text.length() + YamlSnakeYamlFormatHandler.SEPARATOR_LENGTH;
            final long places = YamlSnakeYamlFormatHandler.MAX_REPEATED_CHARACTERS / perPlace + 1;

            final String atTheLimit = handler.serialize(java.util.Collections.nCopies((int) places, text));
            final String overTheLimit = handler.serialize(java.util.Collections.nCopies((int) places + 1, text));

            assertThat(atTheLimit).doesNotContain("&");
            assertThat(overTheLimit).containsOnlyOnce("&");
        }

        @Test
        @DisplayName("a long list in a few places is written once when writing it in full would add more than the "
                + "fixed number of characters")
        void longListInFewPlaces() {
            final String yaml = "m: &m [" + "0,".repeat(145_000) + "0]\nr: [" + "*m, ".repeat(48) + "*m]\n";

            final Object parsed = handler.parse(yaml);
            final String compact = handler.serialize(parsed);
            final String pretty = handler.serializePretty(parsed);

            assertThat(compact).contains("&").contains("*");
            assertThat(compact.length()).isLessThan(2 * yaml.length());
            assertThat(pretty.length()).isLessThan(4 * yaml.length());
        }

        @Test
        @DisplayName("one default map in 30000 entries is written in full in each entry and read back")
        @SuppressWarnings("unchecked")
        void sharedDefaultInManyEntries() {
            final Map<String, Object> pos = new LinkedHashMap<>();
            for (int f = 0; f < 10; f++) {
                pos.put("f" + f, f);
            }
            final List<Object> entries = new java.util.ArrayList<>();
            for (int i = 0; i < 30_000; i++) {
                final Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", i);
                entry.put("pos", pos);
                entries.add(entry);
            }
            final Map<String, Object> data = new LinkedHashMap<>();
            data.put("entries", entries);

            final String written = handler.serialize(data);

            assertThat(written).doesNotContain("&id").doesNotContain("*id");
            final Map<String, Object> read = (Map<String, Object>) handler.parse(written);
            assertThat((List<Object>) read.get("entries")).hasSize(30_000).last().isEqualTo(Map.of("id", 29_999,
                    "pos", pos));
        }

        @Test
        @DisplayName("a list in a few places is written in full while that adds no more than the fixed number of "
                + "characters")
        void shortListInFewPlaces() {
            final String yaml = "m: &m [" + "0,".repeat(999) + "0]\nr: [" + "*m, ".repeat(48) + "*m]\n";

            final String compact = handler.serialize(handler.parse(yaml));

            assertThat(compact).doesNotContain("&").doesNotContain("*");
        }

        @Test
        @DisplayName("a short text whose escapes make it long counts with its written length")
        void escapedTextCountsWrittenLength() {
            final String text = "\u0001\u0002\u0003\u0004";
            final long written = YamlSnakeYamlFormatHandler.RepeatedValues.writtenLength(text);
            final int places = (int) (YamlSnakeYamlFormatHandler.MAX_REPEATED_CHARACTERS
                    / (written + YamlSnakeYamlFormatHandler.SEPARATOR_LENGTH) + 2);

            final String output = handler.serialize(java.util.Collections.nCopies(places, text));

            assertThat(written).isGreaterThan(text.length());
            assertThat(output).contains("&id").contains("*id");
            assertThat(output.length()).isLessThan(places * 12);
        }

        @Test
        @DisplayName("a map in so many places that writing it in full would repeat too much is written once")
        void sharedMapOverTheLimit() {
            final Map<String, Object> shared = new LinkedHashMap<>();
            for (int i = 0; i < 100; i++) {
                shared.put("field" + i, i);
            }
            final List<Object> places = java.util.Collections.nCopies(100_000, shared);

            final String output = handler.serializePretty(places);

            assertThat(output).containsOnlyOnce("&id").contains("field99: 99");
            assertThat(output.split("\\*id", -1)).hasSize(100_000);
            assertThat(output.length()).isLessThan(2_000_000);
        }

        @Test
        @DisplayName("an object of another kind is measured without its text")
        void otherObjectsAreNotTurnedIntoText() {
            final Map<String, Object> data = new LinkedHashMap<>();
            data.put("bean", new NoText());

            final String output = handler.serialize(data);

            assertThat(output).contains("bean: !!").contains("NoText");
        }

        @Test
        @DisplayName("a map in a few places is written in full at each place")
        void sharedMapUnderTheLimit() {
            final Map<String, Object> shared = new LinkedHashMap<>();
            shared.put("x", 1);
            shared.put("y", 2);

            final String output = handler.serializePretty(List.of(shared, shared, Map.of("z", shared)));

            assertThat(output).doesNotContain("&").doesNotContain("*");
            assertThat(output).isEqualTo("- x: 1\n  y: 2\n- x: 1\n  y: 2\n- z:\n    x: 1\n    y: 2\n");
        }

        @Test
        @DisplayName("a text of 63 characters that 990000 aliases repeat is written within three times the input")
        void shortTextAlias() {
            final String yaml = "a: &a " + "t".repeat(63) + "\nb: [" + "*a,".repeat(990_000) + "*a]\n";

            final String written = handler.serialize(handler.parse(yaml));

            assertThat(written.length()).isLessThan(3 * yaml.length());
        }

        @Test
        @DisplayName("short texts, and equal texts that are different objects, are written in full at each place")
        void shortAndDistinctTexts() {
            final Map<String, Object> data = new LinkedHashMap<>();
            final String shortText = "y".repeat(63);
            data.put("short", List.of(shortText, shortText));
            data.put("equal", List.of("z".repeat(100), new String("z".repeat(100))));

            final String written = handler.serialize(data);

            assertThat(written).doesNotContain("&").doesNotContain("*");
        }
    }

    @Nested
    @DisplayName("Unicode white space")
    class UnicodeWhiteSpace {

        @Test
        @DisplayName("a text of white space that YAML does not count as white space is read back from the output")
        void roundTrip() {
            for (final String text : new String[]{"\u2000", "\u3000", "\u1680"}) {
                final Object parsed = handler.parse("'" + text + "'");
                final String written = handler.serialize(parsed);

                assertThat(handler.parse(written)).isEqualTo(text);
            }
        }

        @Test
        @DisplayName("content of nothing but spaces, tabs and line breaks is still refused")
        void blank() {
            assertThatThrownBy(() -> handler.parse(" \t\r\n\uFEFF\u0085\u2028\u2029"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Cannot parse empty or whitespace-only content");
        }
    }

    @Nested
    @DisplayName("Messages of the parser")
    class ParserMessages {

        @Test
        @DisplayName("name the kind and the place of an error, not the content")
        void noContent() {
            assertThatThrownBy(() -> handler.parse("a: [SECRET-TOKEN-1234\nb: {"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse YAML: ")
                    .hasMessageContaining("line")
                    .hasMessageNotContaining("SECRET");
        }
    }

    @Nested
    @DisplayName("Keys of maps")
    class Keys {

        /**
         * Returns YAML whose lists {@code a0} to {@code a<levels>} each hold the one before twice, and a map whose key
         * is the last of them.
         */
        private String nestedAliasKey(final int levels) {
            final StringBuilder yaml = new StringBuilder("x:\n  a0: &a0 [" + "0,".repeat(999) + "0]\n");
            for (int i = 1; i <= levels; i++) {
                yaml.append("  a").append(i).append(": &a").append(i).append(" [*a").append(i - 1).append(", *a")
                        .append(i - 1).append("]\n");
            }
            return yaml.append("y:\n  ? *a").append(levels).append("\n  : 1\n").toString();
        }

        @Test
        @DisplayName("a key that is a list with nested aliases is refused at once, without its content")
        void nestedAliasesInAKey() {
            final String yaml = nestedAliasKey(24);

            assertThat(org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(20),
                    () -> org.assertj.core.api.Assertions.catchThrowable(() -> handler.parse(yaml))))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageNotContaining("0,0")
                    .cause().hasMessage("A key of a map that is a list or map contains an alias");
        }

        @Test
        @DisplayName("a key that is an alias of a list inside a list is refused")
        void aliasInsideAKey() {
            assertThatThrownBy(() -> handler.parse("a: &a [1, 2]\nb:\n  ? [x, *a]\n  : 1\n"))
                    .isInstanceOf(FormatParseException.class)
                    .cause().hasMessageContaining("contains an alias");
        }

        @Test
        @DisplayName("a key that is a list without aliases, and texts that are aliases, are read as before")
        @SuppressWarnings("unchecked")
        void keysWithoutAliases() {
            final Map<Object, Object> parsed = (Map<Object, Object>) handler.parse(
                    "a: &a text\nb: *a\nc:\n  ? [1, 2]\n  : 3\n");

            assertThat(parsed.get("b")).isEqualTo("text");
            assertThat((Map<Object, Object>) parsed.get("c")).containsValue(3);
        }

        @Test
        @DisplayName("a key that occurs twice keeps its last value and logs no warning with the key")
        @SuppressWarnings("unchecked")
        void duplicateKeysWithoutWarning() {
            final java.util.List<java.util.logging.LogRecord> records = new java.util.ArrayList<>();
            final java.util.logging.Handler capture = new java.util.logging.Handler() {
                @Override
                public void publish(final java.util.logging.LogRecord record) {
                    records.add(record);
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            };
            final java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
            root.addHandler(capture);
            try {
                final Map<String, Object> parsed = (Map<String, Object>) handler.parse(
                        "SECRET-TOKEN-4711: 1\nSECRET-TOKEN-4711: 2\n");

                assertThat(parsed).containsEntry("SECRET-TOKEN-4711", 2);
            } finally {
                root.removeHandler(capture);
            }
            assertThat(records).noneMatch(record -> String.valueOf(record.getMessage()).contains("SECRET")
                    || java.util.Arrays.toString(record.getParameters()).contains("SECRET"));
        }

        /**
         * Returns a text of {@code bits} pairs, each {@code Aa} or {@code BB} after the bits of {@code i}; all such
         * texts of the same length have the same hash code.
         */
        private String collidingText(final int i, final int bits) {
            final StringBuilder text = new StringBuilder();
            for (int k = 0; k < bits; k++) {
                text.append(((i >> k) & 1) == 0 ? "Aa" : "BB");
            }
            return text.toString();
        }

        /**
         * Returns a whole number of more than 32 bits, different for each {@code i}, whose hash code is {@code hash}.
         */
        private long collidingNumber(final int i, final int hash) {
            final long high = 0x10000000L + i;
            return (high << 32) | ((hash ^ (int) high) & 0xFFFFFFFFL);
        }

        /**
         * Returns the lines of {@code texts} texts and {@code numbers} numbers of one hash code, each with the given
         * start and end.
         */
        @NotNull
        private String mixedLines(final int texts, final int numbers, @NotNull final String start,
                                  @NotNull final String end) {
            final int hash = collidingText(0, 11).hashCode();
            final StringBuilder lines = new StringBuilder();
            for (int i = 0; i < texts; i++) {
                lines.append(start).append(collidingText(i, 11)).append(end);
            }
            for (int i = 0; i < numbers; i++) {
                lines.append(start).append(collidingNumber(i, hash)).append(end);
            }
            return lines.toString();
        }

        @Test
        @DisplayName("a map of 50 texts and 50 numbers of one hash code, 100 keys, is read")
        @SuppressWarnings("unchecked")
        void hundredMixedKeysRead() {
            final Map<String, Object> parsed = (Map<String, Object>) handler.parse(
                    "m:\n" + mixedLines(50, 50, "  ", ": 1\n"));

            assertThat((Map<Object, Object>) parsed.get("m")).hasSize(100);
        }

        @Test
        @DisplayName("a map of 51 texts and 50 numbers of one hash code is refused, with its place and no content")
        void hundredAndOneMixedKeysRefused() {
            assertThatThrownBy(() -> handler.parse("m:\n" + mixedLines(51, 50, "  ", ": 1\n")))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The map at line 2, column 3 has more than 100"
                            + " keys with the same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("a !!set of 51 texts and 50 numbers of one hash code is refused, and 100 elements are read")
        @SuppressWarnings("unchecked")
        void mixedSetElements() {
            final Map<String, Object> parsed = (Map<String, Object>) handler.parse(
                    "s: !!set\n" + mixedLines(50, 50, "  ? ", "\n"));

            assertThat((java.util.Set<Object>) parsed.get("s")).hasSize(100);
            assertThatThrownBy(() -> handler.parse("s: !!set\n" + mixedLines(51, 50, "  ? ", "\n")))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The set at line 1, column 4 has more than 100"
                            + " elements with the same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("numbers that a merge key brings in count for the map with its own texts")
        void mixedKeysThroughMerge() {
            final String yaml = "n: &n\n" + mixedLines(0, 51, "  ", ": 1\n")
                    + "m:\n  <<: *n\n" + mixedLines(50, 0, "  ", ": 1\n");

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The map at line 54, column 3 has more than 100"
                            + " keys with the same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("keys that are lists count with numbers of the same hash code")
        void listKeysAndNumbersOfOneHashCode() {
            // The hash code of a list of one text is 31 plus the hash code of the text
            final int hash = 31 + collidingText(0, 9).hashCode();
            final StringBuilder yaml = new StringBuilder("m:\n");
            for (int i = 0; i < 51; i++) {
                yaml.append("  ? [").append(collidingText(i, 9)).append("]\n  : 1\n");
            }
            for (int i = 0; i < 50; i++) {
                yaml.append("  ").append(collidingNumber(i, hash)).append(": 1\n");
            }

            assertThatThrownBy(() -> handler.parse(yaml.toString()))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The map at line 2, column 3 has more than 100"
                            + " keys with the same hash code that Java cannot keep apart quickly");
        }

        @Test
        @DisplayName("2,000 maps that each hold one text and one number of the same hash code are read")
        @SuppressWarnings("unchecked")
        void manyMapsWithOneMixedPairRead() {
            final StringBuilder yaml = new StringBuilder("l:\n");
            for (int i = 0; i < 2_000; i++) {
                // "a" and 97, "true" and 1231 have the same hash code
                yaml.append("  - {a: 1, 97: 2, true: 3, 1231: 4}\n");
            }

            final Map<String, Object> parsed = (Map<String, Object>) handler.parse(yaml.toString());

            assertThat((List<Object>) parsed.get("l")).hasSize(2_000);
        }

        @Test
        @DisplayName("maps with many texts and numbers of different hash codes, and texts of one hash code, are read")
        @SuppressWarnings("unchecked")
        void otherKeysRead() {
            final StringBuilder yaml = new StringBuilder("m:\n");
            for (int i = 0; i < 5_000; i++) {
                yaml.append("  k").append(i).append(": 1\n  ").append(1_000_000 + i).append(": 2\n");
            }
            yaml.append("t:\n");
            for (int i = 0; i < 2_048; i++) {
                yaml.append("  ").append(collidingText(i, 11)).append(": 1\n");
            }

            final Map<String, Object> parsed = (Map<String, Object>) handler.parse(yaml.toString());

            assertThat((Map<Object, Object>) parsed.get("m")).hasSize(10_000).containsEntry(1_004_999, 2);
            assertThat((Map<Object, Object>) parsed.get("t")).hasSize(2_048);
        }

        @Test
        @DisplayName("a few keys of different kinds with one hash code are read")
        @SuppressWarnings("unchecked")
        void fewMixedKeysRead() {
            // "a" and 97 have the same hash code
            final Map<String, Object> parsed = (Map<String, Object>) handler.parse("m:\n  a: 1\n  97: 2\n");

            assertThat((Map<Object, Object>) parsed.get("m")).containsEntry("a", 1).containsEntry(97, 2);
        }
    }
    @Nested
    @DisplayName("Long integers")
    class LongIntegers {

        @Test
        @DisplayName("reads an integer of MAX_INTEGER_LENGTH characters")
        @SuppressWarnings("unchecked")
        void withinTheLimit() {
            final String digits = "9".repeat(YamlSnakeYamlFormatHandler.MAX_INTEGER_LENGTH);
            final Map<String, Object> parsed = (Map<String, Object>) handler.parse("a: !!int " + digits);

            assertThat(parsed.get("a")).isEqualTo(new java.math.BigInteger(digits));
        }

        @Test
        @DisplayName("refuses a longer integer with a message without its digits")
        void longer() {
            final String digits = "9".repeat(YamlSnakeYamlFormatHandler.MAX_INTEGER_LENGTH + 1);

            assertThatThrownBy(() -> handler.parse("a: !!int " + digits))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: An integer is longer than "
                            + YamlSnakeYamlFormatHandler.MAX_INTEGER_LENGTH + " characters");
        }

        @Test
        @DisplayName("reads a plain scalar of many digits as a text, as before")
        @SuppressWarnings("unchecked")
        void plainDigits() {
            final String digits = "9".repeat(5000);

            assertThat(((Map<String, Object>) handler.parse("a: " + digits)).get("a")).isEqualTo(digits);
        }
    }

    @Nested
    @DisplayName("The null of SnakeYamlOps")
    class NullSentinel {

        @Test
        @DisplayName("is written as null, also in several places and in lists")
        void writtenAsNull() {
            final Map<String, Object> data = new LinkedHashMap<>();
            data.put("n", SnakeYamlOps.NULL);
            data.put("m", new LinkedHashMap<>(Map.of("k", SnakeYamlOps.NULL)));
            data.put("l", List.of(1, SnakeYamlOps.NULL));

            assertThat(handler.serializePretty(data)).isEqualTo("""
                    n: null
                    m:
                      k: null
                    l:
                    - 1
                    - null
                    """);
            assertThat(handler.serialize(data)).isEqualTo("{n: null, m: {k: null}, l: [1, null]}\n");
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
                    .hasMessage("Failed to parse YAML: YAMLException: The merge keys of the document bring in more"
                            + " than 262144 entries and more than 2 times the 8228 entries that it holds without"
                            + " them");
        }

        @Test
        @DisplayName("counts each map of a merge key with a list of maps")
        void refusesMoreMergedEntriesOfLists() {
            final String yaml = merging(8_193, 1, 16, "<<: [*a, *a]");

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The merge keys of the document bring in more"
                            + " than 262144 entries and more than 2 times the 8212 entries that it holds without"
                            + " them");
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
                    .hasMessage("Failed to parse YAML: YAMLException: The merge keys of the document bring in more"
                            + " than 262144 entries and more than 2 times the 135167 entries that it holds without"
                            + " them");
        }

        @Test
        @DisplayName("refuses a settings file whose 49 maps merge one map of 33,001 entries, within a few seconds")
        void refusesManyMergesOfALargeMap() {
            // The shape of a file of 230 KB that took more than 512 MB of heap to migrate: the document holds
            // 33,001 + 52 + 49 = 33,102 entries, and the merges would bring in 49 * 33,001 = 1,617,049
            final StringBuilder yaml = new StringBuilder("dataVersion: 1\ncolorScheme: dark\na: &a {");
            for (int i = 0; i < 33_000; i++) {
                yaml.append('e').append(i).append(": 1,");
            }
            yaml.append("z: 1}\n");
            for (int i = 0; i < 49; i++) {
                yaml.append('m').append(i).append(": {<<: *a, y: 1}\n");
            }
            final String text = yaml.toString();

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThatThrownBy(() -> handler.parse(text))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The merge keys of the document bring in more"
                            + " than 262144 entries and more than 2 times the 33102 entries that it holds without"
                            + " them"));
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
                    .containsEntry(List.of("k1"), 1).containsEntry(List.of("k500"), 500);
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
        void refusesMoreThanTheLimit(@NotNull final String name, @NotNull final String start,
                                     @NotNull final String pattern, final int count) {
            final String yaml = start + entries(pattern, 1, count);

            assertThatThrownBy(() -> handler.parse(yaml))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessageStartingWith("Failed to parse YAML: YAMLException: The keys of maps and the elements"
                            + " of sets that are lists, maps or sets hold more than 1000 values (reached at line ")
                    .hasMessageNotContaining("k1");
        }

        @Test
        @DisplayName("refuses one key that is a list of 1,000 values and names where the limit was passed")
        void refusesOneLongKey() {
            assertThatThrownBy(() -> handler.parse("? [" + entries("#, ", 1, 999) + "1000]\n: x\n"))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The keys of maps and the elements of sets that"
                            + " are lists, maps or sets hold more than 1000 values (reached at line 1, column 4)");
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
                    .containsEntry(List.of("Aa", "Aa", "Aa", "Aa", "Aa", "Aa"), 0)
                    .containsEntry(List.of("BB", "BB", "BB", "BB", "BB", "BB"), 63);
        }

        @Test
        @DisplayName("does not count keys and elements that are texts or numbers")
        void scalarKeysAreNotCounted() {
            final Object parsed = handler.parse("m:\n" + entries("  k#: #\n", 1, 2_000) + "s: !!set\n"
                    + entries("  ? #\n", 1, 2_000));

            assertThat(((Map<?, ?>) parsed).get("m")).asInstanceOf(InstanceOfAssertFactories.MAP).hasSize(2_000);
            assertThat(((Map<?, ?>) parsed).get("s")).asInstanceOf(InstanceOfAssertFactories.COLLECTION)
                    .hasSize(2_000);
        }

        @Test
        @DisplayName("refuses a settings file with 10,000 keys that are lists with equal hash codes, within a few"
                + " seconds")
        void refusesManyKeysWithEqualHashCodes() {
            // The shape of a file of 630 KB that took more than 30 seconds to read: each key is a list of 17 texts
            // "Aa" or "BB", so all keys have the same hash code. The keys are counted from the last one, each from
            // its end: 55 keys hold 990 values, the 1,001st is the 8th text, at column 27, of the 56th key from the
            // end, key 9,944 on line 4 + 2 * 9,944 = 19,892
            final StringBuilder yaml = new StringBuilder("dataVersion: 1\ncolorScheme: dark\nk:\n");
            for (int i = 0; i < 10_000; i++) {
                yaml.append("  ? [");
                for (int bit = 0; bit < 17; bit++) {
                    yaml.append((i >> bit & 1) == 0 ? "Aa" : "BB").append(bit < 16 ? "," : "]\n  : 1\n");
                }
            }
            final String text = yaml.toString();

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThatThrownBy(() -> handler.parse(text))
                    .isInstanceOf(FormatParseException.class)
                    .hasMessage("Failed to parse YAML: YAMLException: The keys of maps and the elements of sets that"
                            + " are lists, maps or sets hold more than 1000 values (reached at line 19892, column"
                            + " 27)"));
        }
    }

    @Nested
    @DisplayName("Round trip with yaml-jackson")
    class RoundTripWithJackson {

        @Test
        @DisplayName("the output of a fix that writes a literal into many entries reads the same with yaml-jackson")
        @SuppressWarnings("unchecked")
        void literal() {
            final String note = "Imported from the old system; check the address before the next delivery.";
            final List<Object> items = new java.util.ArrayList<>();
            for (int i = 0; i < 3; i++) {
                final Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", i);
                item.put("note", note);
                items.add(item);
            }
            final YamlJacksonFormatHandler jackson = new YamlJacksonFormatHandler();

            for (final String written : List.of(handler.serialize(items), handler.serializePretty(items))) {
                final com.fasterxml.jackson.databind.JsonNode read = jackson.parse(written);
                assertThat(read).hasSize(3);
                assertThat(read.get(2).get("note").asText()).isEqualTo(note);
                final List<Object> back = (List<Object>) handler.parse(jackson.serialize(read));
                assertThat(back).isEqualTo(items);
            }
        }

        @Test
        @DisplayName("an output with aliases is refused by yaml-jackson instead of being read as texts")
        void aliases() {
            final String text = "t".repeat(10_000);
            final String written = handler.serialize(java.util.Collections.nCopies(4_000, text));
            final YamlJacksonFormatHandler jackson = new YamlJacksonFormatHandler();

            assertThat(written).contains("*id");
            assertThatThrownBy(() -> jackson.parse(written)).isInstanceOf(FormatParseException.class)
                    .hasMessageContaining("YAML aliases are not supported by the yaml-jackson format");
        }
    }
}
