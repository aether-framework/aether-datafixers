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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Loads and saves the settings of the editor and migrates them on the way. */
public final class SettingsStore {

    private static final TypeReference SETTINGS = new TypeReference("settings");

    private SettingsStore() {
    }

    // @start region="howto-migrate-on-load"
    public static JsonObject load(AetherDataFixer fixer, Path file)
            throws IOException {
        JsonObject settings = JsonParser.parseString(Files.readString(file))
                .getAsJsonObject();
        DataVersion stored = storedVersion(settings);
        DataVersion current = fixer.currentVersion();
        if (stored.compareTo(current) > 0) {
            throw new IOException("Settings of version " + stored.getVersion()
                    + " need a newer release of the editor.");
        }
        if (settings.has("version") && stored.equals(current)) {
            return settings; // nothing to do, nothing to write
        }

        TaggedDynamic old = new TaggedDynamic(
                SETTINGS, new Dynamic<>(GsonOps.INSTANCE, settings));
        TaggedDynamic updated = fixer.update(old, stored, current);
        JsonObject migrated = (JsonObject) updated.value().value();
        migrated.addProperty("version", current.getVersion());

        String copy = file.getFileName() + ".v" + stored.getVersion();
        Files.copy(file, file.resolveSibling(copy),
                StandardCopyOption.REPLACE_EXISTING);
        save(file, migrated);
        return migrated;
    }
    // @end

    // @start region="howto-detect-version"
    static DataVersion storedVersion(JsonObject settings) {
        if (settings.has("version")) {
            return new DataVersion(settings.get("version").getAsInt());
        }
        // No version stored: only version 2 uses the name "theme".
        return new DataVersion(settings.has("theme") ? 2 : 1);
    }
    // @end

    // @start region="howto-safe-save"
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls() // otherwise Gson leaves out fields that are null
            .create();

    static void save(Path file, JsonObject settings) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temporary, GSON.toJson(settings));
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
    }
    // @end
}
