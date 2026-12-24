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

package de.splatgames.aether.datafixers.examples.docs.howto.formats;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads settings that earlier releases stored as YAML and that are JSON from now on. */
public final class SettingsLoader {

    // @start region="howto-formats-switch"
    public static JsonObject load(AetherDataFixer fixer, Path folder)
            throws IOException {
        Dynamic<JsonElement> settings = read(folder);
        DataVersion stored = new DataVersion(settings.value()
                .getAsJsonObject().get("version").getAsInt());
        DataVersion current = fixer.currentVersion();

        TaggedDynamic updated = fixer.update(new TaggedDynamic(
                new TypeReference("settings"), settings), stored, current);
        JsonObject migrated = (JsonObject) updated.value().value();
        migrated.addProperty("version", current.getVersion());
        return migrated;
    }

    private static Dynamic<JsonElement> read(Path folder) throws IOException {
        Path json = folder.resolve("settings.json");
        if (Files.exists(json)) {
            return new Dynamic<>(GsonOps.INSTANCE,
                    JsonParser.parseString(Files.readString(json)));
        }
        String text = Files.readString(folder.resolve("settings.yml"));
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        Object loaded = SnakeYamlOps.wrap(yaml.load(text));
        return new Dynamic<>(SnakeYamlOps.INSTANCE, loaded)
                .convert(GsonOps.INSTANCE);
    }
    // @end

    private SettingsLoader() {
    }
}
