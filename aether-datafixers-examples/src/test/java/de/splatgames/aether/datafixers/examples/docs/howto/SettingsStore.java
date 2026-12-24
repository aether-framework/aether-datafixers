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

public final class SettingsStore {

    private static final TypeReference SETTINGS = new TypeReference("settings");

    private SettingsStore() {
    }

    // @start region="howto-migrate-on-load"
    public static JsonObject load(AetherDataFixer fixer, Path file) throws IOException {
        JsonObject settings = JsonParser.parseString(Files.readString(file))
                .getAsJsonObject();
        DataVersion stored = storedVersion(settings);
        if (stored.equals(fixer.currentVersion())) {
            return settings;
        }

        TaggedDynamic old = new TaggedDynamic(
                SETTINGS, new Dynamic<>(GsonOps.INSTANCE, settings));
        TaggedDynamic current = fixer.update(old, stored, fixer.currentVersion());
        JsonObject migrated = (JsonObject) current.value().value();
        migrated.addProperty("version", fixer.currentVersion().getVersion());

        Files.copy(file, file.resolveSibling(file.getFileName() + ".v" + stored.getVersion()),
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
        // Files without a version: only version 1 had the field "colorScheme".
        return new DataVersion(settings.has("colorScheme") ? 1 : 2);
    }
    // @end

    // @start region="howto-safe-save"
    static void save(Path file, JsonObject settings) throws IOException {
        Path directory = file.toAbsolutePath().getParent();
        Path temporary = Files.createTempFile(directory, "settings", ".tmp");
        Files.writeString(temporary, settings.toString());
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
    }
    // @end
}
