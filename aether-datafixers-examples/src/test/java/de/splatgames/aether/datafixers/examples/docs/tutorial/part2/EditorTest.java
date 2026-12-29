/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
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

package de.splatgames.aether.datafixers.examples.docs.tutorial.part2;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EditorTest {

    @TempDir
    private Path directory;

    @Test
    void storesTheVersionAndTheSecondRunChangesNothing() throws Exception {
        Path file = DocsFiles.copy("tutorial/part2/settings-v1.json", directory);
        String expected = DocsFiles.text("tutorial/part2/settings-v2.json");

        assertThat(DocsFiles.output(() -> Editor.main(new String[]{file.toString()})))
                .isEqualTo(DocsFiles.text("tutorial/part2/output.txt"));
        assertThat(Files.readString(file)).isEqualTo(expected);

        Editor.main(new String[]{file.toString()});
        assertThat(Files.readString(file)).isEqualTo(expected);
    }

    @Test
    void rejectsAFileOfANewerVersion() {
        Path newer = DocsFiles.path("tutorial/part2/settings-newer.json");

        assertThatThrownBy(() -> SettingsFile.load(newer))
                .isInstanceOf(IOException.class)
                .hasMessage(DocsFiles.text("tutorial/part2/newer-message.txt").trim());
    }

    @Test
    void usesTheDefaultForAFileWithoutATheme() throws Exception {
        Path file = Files.writeString(
                directory.resolve("settings.json"), "{\"fontSize\":14}");

        assertThat(DocsFiles.output(() -> Editor.main(new String[]{file.toString()})))
                .isEqualTo("Theme: light\n");
        assertThat(JsonParser.parseString(Files.readString(file)))
                .isEqualTo(JsonParser.parseString("{\"fontSize\":14,\"version\":2}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "dark", "[1]", "{\"theme\":", "{\"version\":\"two\"}"})
    void reportsAFileItCannotReadAndKeepsIt(String content) throws Exception {
        Path file = Files.writeString(directory.resolve("settings.json"), content);

        assertThatThrownBy(() -> Editor.main(new String[]{file.toString()}))
                .isInstanceOf(IOException.class)
                .hasMessage("Cannot read the settings in " + file);
        assertThat(Files.readString(file)).isEqualTo(content);
    }
}
