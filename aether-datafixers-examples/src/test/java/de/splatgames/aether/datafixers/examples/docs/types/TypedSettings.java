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

package de.splatgames.aether.datafixers.examples.docs.types;

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.howto.Settings;

public final class TypedSettings {

    private static final TypeReference SETTINGS = new TypeReference("settings");
    private static final DataVersion CURRENT = new DataVersion(2);

    private TypedSettings() {
    }

    // @start region="howto-decode"
    public static Settings load(AetherDataFixer fixer, JsonElement json) {
        TaggedDynamic old = new TaggedDynamic(
                SETTINGS, new Dynamic<>(GsonOps.INSTANCE, json));
        TaggedDynamic current = fixer.update(old, new DataVersion(1), CURRENT);
        return fixer.decode(CURRENT, current);
    }
    // @end

    // @start region="howto-encode"
    public static JsonElement save(AetherDataFixer fixer, Settings settings) {
        TaggedDynamic data = fixer.encode(CURRENT, SETTINGS, settings,
                GsonOps.INSTANCE);
        return (JsonElement) data.value().value();
    }
    // @end
}
