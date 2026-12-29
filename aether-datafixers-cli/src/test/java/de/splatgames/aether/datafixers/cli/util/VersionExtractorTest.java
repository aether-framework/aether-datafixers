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

package de.splatgames.aether.datafixers.cli.util;

import org.jetbrains.annotations.NotNull;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.cli.format.YamlSnakeYamlFormatHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

@DisplayName("VersionExtractor")
class VersionExtractorTest {

    @Nested
    @DisplayName("extract()")
    class Extract {

        @Test
        @DisplayName("extracts version from simple field")
        void extractsFromSimpleField() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", 100);

            final DataVersion version = VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion");

            assertThat(version.getVersion()).isEqualTo(100);
        }

        @Test
        @DisplayName("reads a version that is a BigDecimal or a BigInteger from the number itself, without its text")
        void readsBigNumbersWithoutTheirText() {
            final Number decimal = new BigDecimal("100.0") {
                @Override
                public String toString() {
                    throw new AssertionError("The decimal was printed");
                }
            };
            final Number whole = new BigInteger("100") {
                @Override
                public String toString() {
                    throw new AssertionError("The whole number was printed");
                }
            };

            assertAll(
                    () -> assertThat(VersionExtractor.extract(Map.of("dataVersion", decimal), SnakeYamlOps.INSTANCE,
                            "dataVersion").getVersion()).isEqualTo(100),
                    () -> assertThat(VersionExtractor.extract(Map.of("dataVersion", whole), SnakeYamlOps.INSTANCE,
                            "dataVersion").getVersion()).isEqualTo(100));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"100.5", "5000000000", "-5000000000", "1e400", "1e-400"})
        @DisplayName("refuses a BigDecimal that is no version, without its text")
        void refusesBigDecimalThatIsNoVersion(final String number) {
            final Number decimal = new BigDecimal(number) {
                @Override
                public String toString() {
                    throw new AssertionError("The decimal was printed");
                }
            };

            assertThatThrownBy(() -> VersionExtractor.extract(Map.of("dataVersion", decimal), SnakeYamlOps.INSTANCE,
                    "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Version field is not a valid integer: dataVersion (a number)");
        }

        @Test
        @DisplayName("extracts version from nested path")
        void extractsFromNestedPath() {
            final JsonObject data = JsonParser.parseString(
                    "{\"meta\":{\"version\":200}}").getAsJsonObject();

            final DataVersion version = VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "meta.version");

            assertThat(version.getVersion()).isEqualTo(200);
        }

        @Test
        @DisplayName("extracts version from deeply nested path")
        void extractsFromDeeplyNestedPath() {
            final JsonObject data = JsonParser.parseString(
                    "{\"level1\":{\"level2\":{\"level3\":{\"version\":300}}}}").getAsJsonObject();

            final DataVersion version = VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "level1.level2.level3.version");

            assertThat(version.getVersion()).isEqualTo(300);
        }

        @Test
        @DisplayName("throws IllegalArgumentException for missing field")
        void throwsForMissingField() {
            final JsonObject data = new JsonObject();
            data.addProperty("other", "value");

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Version field not found");
        }

        @Test
        @DisplayName("throws IllegalArgumentException for missing nested path")
        void throwsForMissingNestedPath() {
            final JsonObject data = new JsonObject();
            data.addProperty("other", "value");

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "meta.version"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Version field not found");
        }

        @Test
        @DisplayName("throws IllegalArgumentException for non-integer version")
        void throwsForNonIntegerVersion() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", "not-a-number");

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("not a valid integer");
        }

        @Test
        @DisplayName("throws IllegalArgumentException for object as version")
        void throwsForObjectAsVersion() {
            final JsonObject data = JsonParser.parseString(
                    "{\"dataVersion\":{\"major\":1,\"minor\":0}}").getAsJsonObject();

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("not a valid integer");
        }

        @Test
        @DisplayName("handles zero version")
        void handlesZeroVersion() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", 0);

            final DataVersion version = VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion");

            assertThat(version.getVersion()).isEqualTo(0);
        }

        @Test
        @DisplayName("handles large version number")
        void handlesLargeVersion() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", Integer.MAX_VALUE);

            final DataVersion version = VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion");

            assertThat(version.getVersion()).isEqualTo(Integer.MAX_VALUE);
        }

        @Test
        @DisplayName("throws IllegalArgumentException for array as version")
        void throwsForArrayAsVersion() {
            final JsonObject data = JsonParser.parseString(
                    "{\"dataVersion\":[1,2,3]}").getAsJsonObject();

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("throws IllegalArgumentException for null value as version")
        void throwsForNullValueAsVersion() {
            final JsonObject data = JsonParser.parseString(
                    "{\"dataVersion\":null}").getAsJsonObject();

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("throws IllegalArgumentException for boolean as version")
        void throwsForBooleanAsVersion() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", true);

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("throws for intermediate path being non-object")
        void throwsForIntermediatePathNonObject() {
            final JsonObject data = new JsonObject();
            data.addProperty("meta", "not-an-object");

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "meta.version"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("throws for empty field path")
        void throwsForEmptyFieldPath() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", 100);

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, ""))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("extracts from empty object (field not found)")
        void throwsForEmptyObject() {
            final JsonObject data = new JsonObject();

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Version field not found");
        }

        @Test
        @DisplayName("handles path with trailing dot")
        void handlesTrailingDot() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", 100);

            // Trailing dot should fail
            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "dataVersion."))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("handles path with leading dot")
        void handlesLeadingDot() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", 100);

            // Leading dot should fail
            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, ".dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("handles path with double dots")
        void handlesDoubleDots() {
            final JsonObject data = new JsonObject();
            data.addProperty("dataVersion", 100);

            assertThatThrownBy(() -> VersionExtractor.extract(
                    data, GsonOps.INSTANCE, "meta..version"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"5000000000", "4294967396", "-5000000000", "100.9", "1e400", "-1",
                "\"100.0\"", "\" 100 \"", "\"-1\"", "\"\"", "\"5000000000\"", "\"v1\"", "\"\u0661\""})
        @DisplayName("rejects everything that is not exactly a version")
        void rejectsInexactVersions(@NotNull final String value) {
            final JsonElement data = JsonParser.parseString("{\"dataVersion\":" + value + "}");

            assertThatThrownBy(() -> VersionExtractor.extract(data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {".nan", ".inf", "-.inf"})
        @DisplayName("rejects the special numbers of YAML with the usual message")
        void rejectsSpecialNumbers(@NotNull final String value) {
            final YamlSnakeYamlFormatHandler yaml = new YamlSnakeYamlFormatHandler();
            final Object data = yaml.parse("dataVersion: " + value + "\n");

            assertThatThrownBy(() -> VersionExtractor.extract(data, yaml.ops(), "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Version field is not a valid integer: dataVersion (a number)");
        }

        @Test
        @DisplayName("names a text by its length only")
        void longValue() {
            final YamlSnakeYamlFormatHandler yaml = new YamlSnakeYamlFormatHandler();
            final Object data = yaml.parse("dataVersion: \"" + "9".repeat(5_000) + "\"\n");

            assertThatThrownBy(() -> VersionExtractor.extract(data, yaml.ops(), "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Version field is not a valid integer: dataVersion (a text of 5000 characters)");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
            "dataVersion: {secret: PASSWORD-hunter2}       | a map",
            "dataVersion: [SECRET-1, SECRET-2]             | a list",
            "dataVersion: &a [[*a]]                        | a list",
            "dataVersion: SECRET-TEXT                      | a text of 11 characters",
            "dataVersion: true                             | a boolean"})
        @DisplayName("names the kind of a value that is no version, never its content")
        void kindOnly(@NotNull final String yamlText, @NotNull final String kind) {
            final Object data = new org.yaml.snakeyaml.Yaml().load(yamlText);

            assertThatThrownBy(() -> VersionExtractor.extract(data, SnakeYamlOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Version field is not a valid integer: dataVersion (" + kind + ")");
        }

        @ParameterizedTest
        @ValueSource(strings = {"1e10000", "1e99999999999", "123456789012345678901234567890"})
        @DisplayName("names a number outside the range of int without its digits")
        void hugeNumber(@NotNull final String value) {
            final JsonElement data = JsonParser.parseString("{\"dataVersion\":" + value + "}");

            assertThatThrownBy(() -> VersionExtractor.extract(data, GsonOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Version field is not a valid integer: dataVersion (a number)");
        }

        @Test
        @DisplayName("names a value with nested aliases without writing them out")
        void aliasChain() {
            // 48 aliases, below the limit of SnakeYAML; written out, the value has 2^24 numbers
            final StringBuilder yamlText = new StringBuilder("l24: &l24 [1]\n");
            for (int i = 23; i >= 0; i--) {
                yamlText.append("l").append(i).append(": &l").append(i).append(" [*l").append(i + 1)
                        .append(", *l").append(i + 1).append("]\n");
            }
            yamlText.append("dataVersion: *l0\n");
            final Object data = new org.yaml.snakeyaml.Yaml().load(yamlText.toString());

            assertThatThrownBy(() -> VersionExtractor.extract(data, SnakeYamlOps.INSTANCE, "dataVersion"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Version field is not a valid integer: dataVersion (a list)");
        }

        @ParameterizedTest
        @ValueSource(strings = {"100", "100.0", "1e2", "\"100\""})
        @DisplayName("accepts whole numbers and strings of digits")
        void acceptsWholeNumbers(@NotNull final String value) {
            final JsonElement data = JsonParser.parseString("{\"dataVersion\":" + value + "}");

            assertThat(VersionExtractor.extract(data, GsonOps.INSTANCE, "dataVersion").getVersion())
                    .isEqualTo(100);
        }
    }
}
