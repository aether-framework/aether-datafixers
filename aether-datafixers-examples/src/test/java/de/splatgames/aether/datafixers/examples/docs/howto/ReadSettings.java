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

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.result.DataResult;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;

public final class ReadSettings {

    private ReadSettings() {
    }

    // @start region="howto-record-read"
    public static Settings read(Dynamic<?> current) {
        return Settings.CODEC.parse(current)
                .getOrThrow(IllegalArgumentException::new);
    }
    // @end

    // @start region="howto-record-write"
    public static JsonElement write(Settings settings) {
        return Settings.CODEC.encodeStart(GsonOps.INSTANCE, settings)
                .getOrThrow(IllegalStateException::new);
    }
    // @end

    // @start region="howto-result"
    public static void print(Dynamic<?> current) {
        DataResult<Settings> result = Settings.CODEC.parse(current);
        result.ifSuccess(settings ->
                System.out.println("Theme: " + settings.theme()));
        result.ifError(message -> System.out.println("Not readable: " + message));
    }
    // @end
}
