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

package de.splatgames.aether.datafixers.examples.docs.tutorial.part3;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EditorTest {

    @TempDir
    private Path directory;

    @Test
    void savesVersionThree() throws Exception {
        Path file = DocsFiles.copy("tutorial/part3/settings-v2.json", directory);

        Editor.main(new String[]{file.toString()});

        assertThat(Files.readString(file))
                .isEqualTo(DocsFiles.text("tutorial/part3/settings-v3.json"));
    }

    @Test
    void stillLoadsVersionOne() throws Exception {
        Path file = DocsFiles.copy("tutorial/part2/settings-v1.json", directory);

        Editor.main(new String[]{file.toString()});

        assertThat(JsonParser.parseString(Files.readString(file)))
                .isEqualTo(JsonParser.parseString(
                        DocsFiles.text("tutorial/part3/settings-v3.json")));
    }

    @Test
    void groupsOnlyTheFieldsThatAreThere() throws Exception {
        assertThat(migrated("{'version':2,'theme':'dark','height':800}"))
                .isEqualTo("{\"version\":3,\"theme\":\"dark\",\"window\":{\"height\":800}}");
        assertThat(migrated("{'version':2,'theme':'dark'}"))
                .isEqualTo("{\"version\":3,\"theme\":\"dark\"}");
    }

    private String migrated(String settings) throws Exception {
        Path file = Files.writeString(directory.resolve("settings.json"), settings.replace('\'', '"'));
        Editor.main(new String[]{file.toString()});
        return JsonParser.parseString(Files.readString(file)).toString();
    }

    @Test
    void usesTheDefaultForAFileWithoutATheme() throws Exception {
        Path file = Files.writeString(
                directory.resolve("settings.json"), "{\"fontSize\":14}");

        assertThat(DocsFiles.output(() -> Editor.main(new String[]{file.toString()})))
                .isEqualTo("Theme: light\n");
        JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertThat(saved.get("fontSize").getAsInt()).isEqualTo(14);
        assertThat(saved.get("version").getAsInt()).isEqualTo(3);
        assertThat(saved.has("theme")).isFalse();
    }
}
