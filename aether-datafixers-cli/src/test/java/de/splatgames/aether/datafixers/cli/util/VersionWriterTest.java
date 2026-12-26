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
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("VersionWriter")
class VersionWriterTest {

    private static final DataVersion TARGET = new DataVersion(4);

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{\"v\":1}|v|{\"v\":4}",
            "{\"v\":1.0}|v|{\"v\":4}",
            "{\"v\":null}|v|{\"v\":4}",
            "{\"v\":\"1\"}|v|{\"v\":\"4\"}",
            "{\"m\":{\"v\":1,\"a\":2}}|m.v|{\"m\":{\"v\":4,\"a\":2}}"})
    @DisplayName("updates an existing field and keeps its form")
    void updates(@NotNull final String before, @NotNull final String path, @NotNull final String after) {
        assertThat(VersionWriter.write(data(before), path, TARGET, false)).isEqualTo(data(after));
        assertThat(VersionWriter.writeIfPresent(data(before), path, TARGET)).isEqualTo(data(after));
    }

    @Test
    @DisplayName("write creates a missing field with its objects, writeIfPresent does not")
    void creates() {
        assertThat(VersionWriter.write(data("{}"), "m.v", TARGET, false)).isEqualTo(data("{\"m\":{\"v\":4}}"));
        assertThat(VersionWriter.write(data("{}"), "v", TARGET, true)).isEqualTo(data("{\"v\":\"4\"}"));
        for (final String json : new String[]{"{}", "{\"m\":{}}", "{\"m\":1}", "[1]", "7"}) {
            assertThat(VersionWriter.writeIfPresent(data(json), "m.v", TARGET)).isEqualTo(data(json));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"[1]", "7", "{\"m\":1}", "{\"m\":[1]}", "{\"m\":{\"v\":{}}}", "{\"m\":{\"v\":[1]}}"})
    @DisplayName("write does not replace a value that is in the way")
    void refuses(@NotNull final String json) {
        assertThatThrownBy(() -> VersionWriter.write(data(json), "m.v", TARGET, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Cannot write the version to m.v");
    }

    @ParameterizedTest
    @ValueSource(strings = {".v", "v.", "m..v", ".", ".."})
    @DisplayName("refuses a path that VersionExtractor refuses, also when the data has such a field")
    void refusesInvalidPath(@NotNull final String path) {
        final Dynamic<JsonElement> data = data("{\"\":{\"v\":1,\"\":{\"v\":1}},\"v\":1,\"m\":{\"\":{\"v\":1}}}");

        assertThatThrownBy(() -> VersionWriter.write(data, path, TARGET, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid field path format: " + path);
        assertThatThrownBy(() -> VersionWriter.writeIfPresent(data, path, TARGET))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid field path format: " + path);
    }

    @Test
    @DisplayName("refuses an empty path like VersionExtractor")
    void refusesEmptyPath() {
        final Dynamic<JsonElement> data = data("{\"\":1}");

        assertThatThrownBy(() -> VersionWriter.write(data, "", TARGET, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Field path cannot be empty");
        assertThatThrownBy(() -> VersionWriter.writeIfPresent(data, "", TARGET))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Field path cannot be empty");
    }

    @NotNull
    private static Dynamic<JsonElement> data(@NotNull final String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }
}
