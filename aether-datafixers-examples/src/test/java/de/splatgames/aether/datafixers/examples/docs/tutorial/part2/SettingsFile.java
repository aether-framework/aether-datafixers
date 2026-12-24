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

// @start region="tutorial-2-settings-file-imports"
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
// @end

// @start region="tutorial-2-settings-file"
public final class SettingsFile {

    private static final Gson GSON = new GsonBuilder()
            .serializeNulls().setPrettyPrinting().create();
    private static final AetherDataFixer FIXER = new DataFixerRuntimeFactory()
            .create(SettingsMigrations.CURRENT, new SettingsMigrations());

    private SettingsFile() {
    }
    // @end

    // @start region="tutorial-2-load"
    public static JsonObject load(Path file) throws IOException {
        JsonObject settings;
        DataVersion stored;
        try {
            settings = JsonParser.parseString(Files.readString(file))
                    .getAsJsonObject();
            stored = storedVersion(settings);
        } catch (RuntimeException e) {
            throw new IOException("Cannot read the settings in " + file, e);
        }
        if (stored.compareTo(FIXER.currentVersion()) > 0) {
            throw new IOException(
                    "The settings were saved by a newer version of the editor: "
                    + stored.getVersion());
        }

        TaggedDynamic old = new TaggedDynamic(
                SettingsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, settings));
        TaggedDynamic current = FIXER.update(old, stored, FIXER.currentVersion());

        JsonObject migrated = (JsonObject) current.value().value();
        migrated.addProperty("version", FIXER.currentVersion().getVersion());
        return migrated;
    }
    // @end

    // @start region="tutorial-2-stored-version"
    private static DataVersion storedVersion(JsonObject settings) {
        if (!settings.has("version")) {
            return new DataVersion(1); // the first release stored no version
        }
        return new DataVersion(settings.get("version").getAsInt());
    }
    // @end

    // @start region="tutorial-2-save"
    public static void save(Path file, JsonObject settings) throws IOException {
        Files.writeString(file, GSON.toJson(settings) + "\n");
    }
    // @end
}
