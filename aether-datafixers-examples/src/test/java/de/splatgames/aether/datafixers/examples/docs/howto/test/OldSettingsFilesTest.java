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

package de.splatgames.aether.datafixers.examples.docs.howto.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsFile;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @start region="howto-old-files"
class OldSettingsFilesTest {

    private static final Path FILES =
            Path.of("src/test/resources/docs/howto/old-settings");

    @ParameterizedTest
    @MethodSource("savedFiles")
    void loadsAsExpected(String name) throws IOException {
        JsonObject loaded = SettingsFile.load(FILES.resolve("saved").resolve(name));

        String expected = Files.readString(
                FILES.resolve("expected").resolve(name));
        assertEquals(JsonParser.parseString(expected), loaded);
    }

    static List<String> savedFiles() throws IOException {
        try (Stream<Path> files = Files.list(FILES.resolve("saved"))) {
            return files.map(file -> file.getFileName().toString())
                    .sorted()
                    .toList();
        }
    }
    // @end

    // @start region="howto-old-files-every-version"
    @Test
    void everyVersionHasASavedFile() throws IOException {
        List<String> names = savedFiles();
        int current = SettingsMigrations.CURRENT.getVersion();
        for (int version = 1; version <= current; version++) {
            String prefix = "v" + version + "-";
            assertTrue(names.stream().anyMatch(name -> name.startsWith(prefix)),
                    "No saved file of version " + version);
        }
    }
    // @end

    // @start region="howto-old-files-twice"
    @ParameterizedTest
    @MethodSource("savedFiles")
    void aSecondLoadChangesNothing(String name, @TempDir Path folder)
            throws IOException {
        JsonObject first = SettingsFile.load(FILES.resolve("saved").resolve(name));

        Path file = folder.resolve("settings.json");
        SettingsFile.save(file, first);
        assertEquals(first, SettingsFile.load(file));
    }
    // @end
}
