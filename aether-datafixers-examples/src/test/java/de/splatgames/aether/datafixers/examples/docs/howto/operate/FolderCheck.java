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

package de.splatgames.aether.datafixers.examples.docs.howto.operate;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.howto.MigrateFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Checks a folder of settings files before and after a batch run. */
public final class FolderCheck {

    private FolderCheck() {
    }

    // @start region="operate-batch-failures"
    static void run(AetherDataFixer fixer, Path folder) throws IOException {
        Map<Path, Exception> failures = MigrateFolder.migrate(fixer, folder);
        failures.forEach((file, failure) -> System.out.println(
                file.getFileName() + ": " + failure.getMessage()));
    }
    // @end

    // @start region="operate-count-versions"
    static Map<String, Integer> countVersions(Path folder) throws IOException {
        List<Path> files;
        try (Stream<Path> entries = Files.list(folder)) {
            files = entries.filter(file -> file.toString().endsWith(".json"))
                    .toList();
        }

        Map<String, Integer> count = new TreeMap<>();
        for (Path file : files) {
            count.merge(versionOf(file), 1, Integer::sum);
        }
        return count;
    }

    private static String versionOf(Path file) {
        try {
            JsonObject settings = JsonParser.parseString(
                    Files.readString(file)).getAsJsonObject();
            return settings.has("version")
                    ? "version " + settings.get("version").getAsInt()
                    : "no version";
        } catch (IOException | RuntimeException e) {
            return "unreadable";
        }
    }
    // @end
}
