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

package de.splatgames.aether.datafixers.examples.docs.howto.structure;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;

public final class ChangePanelsByKind extends SchemaDataFix {

    public ChangePanelsByKind(SchemaRegistry schemas) {
        super("change-panels-by-kind",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    // @start region="howto-structure-by-kind"
    @Override
    protected TypeRewriteRule makeRule(
            Schema inputSchema, Schema outputSchema) {
        return Rules.transformField(GsonOps.INSTANCE, "panels",
                panels -> updateAll(panels));
    }

    private static <T> Dynamic<T> updateAll(Dynamic<T> panels) {
        return panels.asListStream()
                .map(entries -> panels.createList(
                        entries.map(ChangePanelsByKind::updatePanel)))
                .result()
                .orElse(panels); // not a list: leave it alone
    }

    private static <T> Dynamic<T> updatePanel(Dynamic<T> panel) {
        String kind = panel.getOptional("kind")
                .flatMap(value -> value.asString().result())
                .orElse("");
        return switch (kind) {
            case "terminal" -> panel.remove("shellVersion");
            case "preview" -> panel.set("live", panel.createBoolean(true));
            default -> panel; // an unknown kind stays as it is
        };
    }
    // @end
}
