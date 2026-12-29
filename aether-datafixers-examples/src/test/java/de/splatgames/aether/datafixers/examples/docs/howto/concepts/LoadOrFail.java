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

package de.splatgames.aether.datafixers.examples.docs.howto.concepts;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsMigrations;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class LoadOrFail {

    private LoadOrFail() {
    }

    // @start region="howto-concepts-load-or-fail"
    static JsonObject load(AetherDataFixer fixer, Path file)
            throws IOException {
        String name = file.getFileName().toString();
        JsonObject json;
        DataVersion stored;
        try {
            json = JsonParser.parseString(Files.readString(file))
                    .getAsJsonObject();
            stored = new DataVersion(
                    json.has("version") ? json.get("version").getAsInt() : 1);
        } catch (RuntimeException e) {
            throw new IOException("Cannot read " + name + ".", e);
        }
        if (stored.compareTo(fixer.currentVersion()) > 0) {
            throw new IOException(name + " was saved by a newer version.");
        }
        TaggedDynamic settings = new TaggedDynamic(
                SettingsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, json));
        try {
            JsonObject current = (JsonObject) fixer
                    .update(settings, stored, fixer.currentVersion())
                    .value().value();
            current.addProperty("version", fixer.currentVersion().getVersion());
            return current;
        } catch (FixException e) {
            throw new IOException("Cannot update " + name
                    + ". The file was not changed.", e);
        }
    }
    // @end
}
