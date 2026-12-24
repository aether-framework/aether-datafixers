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

package de.splatgames.aether.datafixers.examples.docs.howto.fields;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;

import java.util.Optional;

public final class AddLayout extends SchemaDataFix {

    public AddLayout(SchemaRegistry schemas) {
        super("add-layout", new DataVersion(1), new DataVersion(2), schemas);
    }

    // @start region="howto-fields-compute-two"
    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.ifFieldMissing(GsonOps.INSTANCE, "layout",
                settings -> addLayout(settings));
    }

    private static <T> Dynamic<T> addLayout(Dynamic<T> settings) {
        Optional<Integer> width = number(settings, "width");
        Optional<Integer> height = number(settings, "height");
        if (width.isEmpty() || height.isEmpty()) {
            return settings;
        }
        String layout = width.get() > height.get() ? "wide" : "tall";
        return settings.set("layout", settings.createString(layout));
    }

    private static <T> Optional<Integer> number(Dynamic<T> settings, String field) {
        return settings.getOptional(field).flatMap(value -> value.asInt().result());
    }
    // @end
}
