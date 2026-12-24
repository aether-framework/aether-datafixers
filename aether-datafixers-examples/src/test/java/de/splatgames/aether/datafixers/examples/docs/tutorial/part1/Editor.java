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

package de.splatgames.aether.datafixers.examples.docs.tutorial.part1;

// @start region="tutorial-1-editor-imports"
import com.google.gson.JsonElement;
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

// @start region="tutorial-1-editor"
public final class Editor {

    public static void main(String[] args) throws IOException {
        Path file = Path.of(args[0]);
        JsonElement old = JsonParser.parseString(Files.readString(file));

        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(SettingsMigrations.CURRENT, new SettingsMigrations());
        TaggedDynamic settings = new TaggedDynamic(
                SettingsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, old));
        TaggedDynamic current = fixer.update(
                settings, new DataVersion(1), SettingsMigrations.CURRENT);

        System.out.println(current.value().value());
    }
}
// @end
