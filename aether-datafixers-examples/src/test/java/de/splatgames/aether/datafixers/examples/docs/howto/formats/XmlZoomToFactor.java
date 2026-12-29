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

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;

public final class XmlZoomToFactor<T> implements DataFix<T> {

    @Override
    public String name() {
        return "zoom-to-factor";
    }

    @Override
    public DataVersion fromVersion() {
        return new DataVersion(1);
    }

    @Override
    public DataVersion toVersion() {
        return new DataVersion(2);
    }

    // @start region="howto-formats-xml-number"
    @Override
    public Dynamic<T> apply(TypeReference type, Dynamic<T> settings,
                            DataFixerContext context) {
        Dynamic<T> zoom = settings.get("zoom");
        if (zoom == null) {
            return settings;
        }
        return settings.set("zoom", toFactor(zoom));
    }

    private static <T> Dynamic<T> toFactor(Dynamic<T> zoom) {
        String text = zoom.asString().result().orElse("");
        try {
            return zoom.createDouble(Integer.parseInt(text.strip()) / 100.0);
        } catch (NumberFormatException e) {
            return zoom; // not a number: leave it alone
        }
    }
    // @end
}
