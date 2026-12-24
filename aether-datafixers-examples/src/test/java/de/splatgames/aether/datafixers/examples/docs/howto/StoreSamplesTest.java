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

package de.splatgames.aether.datafixers.examples.docs.howto;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class StoreSamplesTest {

    private final AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new RenameTheme<>());

    @TempDir
    private Path directory;

    @Test
    void migratesOnceAndKeepsACopy() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        String before = DocsFiles.text("howto/load-before.json");
        String after = DocsFiles.text("howto/load-after.json").trim();

        SettingsStore.load(fixer, file);

        assertThat(Files.readString(file)).isEqualTo(after);
        assertThat(Files.readString(directory.resolve("settings.json.v1"))).isEqualTo(before);

        SettingsStore.load(fixer, file);
        assertThat(Files.readString(file)).isEqualTo(after);
        assertThat(directory.resolve("settings.json.v2")).doesNotExist();
    }

    @Test
    void detectsTheVersionOfAFileThatStoresNone() {
        assertThat(version("{\"colorScheme\":\"dark\"}")).isEqualTo(new DataVersion(1));
        assertThat(version("{\"theme\":\"dark\"}")).isEqualTo(new DataVersion(2));
        assertThat(version("{\"version\":7}")).isEqualTo(new DataVersion(7));
    }

    @Test
    void aBrokenFileDoesNotStopTheOthers() throws Exception {
        Path broken = Files.writeString(directory.resolve("ada.json"), "{\"colorScheme\":");
        Path good = DocsFiles.copy("howto/load-before.json", directory);

        Map<Path, Exception> failures = MigrateFolder.migrate(fixer, directory);

        assertThat(failures).containsOnlyKeys(broken);
        assertThat(Files.readString(broken)).isEqualTo("{\"colorScheme\":");
        assertThat(Files.readString(good)).contains("\"version\": 2");
    }

    private static DataVersion version(String json) {
        return SettingsStore.storedVersion(JsonParser.parseString(json).getAsJsonObject());
    }
}
