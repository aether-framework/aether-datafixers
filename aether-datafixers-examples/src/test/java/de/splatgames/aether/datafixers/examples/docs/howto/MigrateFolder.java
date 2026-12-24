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

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.core.AetherDataFixer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

public final class MigrateFolder {

    private MigrateFolder() {
    }

    // @start region="howto-migrate-folder"
    public static Map<Path, Exception> migrate(AetherDataFixer fixer, Path folder)
            throws IOException {
        List<Path> files;
        try (Stream<Path> entries = Files.list(folder)) {
            files = entries.filter(file -> file.toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }

        Map<Path, Exception> failures = new TreeMap<>();
        for (Path file : files) {
            try {
                requireSettings(file);
                SettingsStore.load(fixer, file);
            } catch (IOException | RuntimeException e) {
                failures.put(file, e); // go on with the other files
            }
        }
        return failures;
    }
    // @end

    // @start region="operate-require-settings"
    private static final Set<String> NAMES =
            Set.of("colorScheme", "theme", "fontSize");

    private static void requireSettings(Path file) throws IOException {
        JsonObject content = JsonParser.parseString(Files.readString(file))
                .getAsJsonObject();
        if (NAMES.stream().noneMatch(content::has)) {
            throw new IOException("No known setting, the file is not changed.");
        }
    }
    // @end
}
