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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
