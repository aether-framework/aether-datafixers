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

import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;

import java.util.Locale;
import java.util.Optional;

// @start region="howto-nested-fields"
public final class UpdateWindow extends SchemaDataFix {

    public UpdateWindow(SchemaRegistry schemas) {
        super("update-window", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.seq(
                Rules.renameFieldAt(GsonOps.INSTANCE, "window.size.w", "width"),
                Rules.transformFieldAt(GsonOps.INSTANCE, "window.title",
                        UpdateWindow::toUpperCase),
                Rules.removeFieldAt(GsonOps.INSTANCE, "window.handle"),
                Rules.addFieldAt(GsonOps.INSTANCE, "window.maximized",
                        new Dynamic<>(GsonOps.INSTANCE,
                                new JsonPrimitive(false))));
    }

    private static Dynamic<?> toUpperCase(Dynamic<?> title) {
        Optional<String> text = title.asString().result();
        return text.isPresent()
                ? title.createString(text.get().toUpperCase(Locale.ROOT))
                : title;
    }
}
// @end
