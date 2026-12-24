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

package de.splatgames.aether.datafixers.examples.docs.tutorial.part4;

// @start region="tutorial-4-fix-imports"
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
// @end

// @start region="tutorial-4-fix"
public final class SettingsV3ToV4 extends SchemaDataFix {

    public SettingsV3ToV4(SchemaRegistry schemas) {
        super("settings-v3-to-v4",
                new DataVersion(3), new DataVersion(4), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.transformField(GsonOps.INSTANCE, "recent",
                recent -> migrateAll(recent));
    }

    private static <T> Dynamic<T> migrateAll(Dynamic<T> recent) {
        return recent.asListStream()
                .map(entries -> recent.createList(
                        entries.map(SettingsV3ToV4::migrateEntry)))
                .result()
                .orElse(recent); // not a list: leave it alone
    }

    private static <T> Dynamic<T> migrateEntry(Dynamic<T> entry) {
        String kind = entry.getOptional("kind")
                .flatMap(value -> value.asString().result())
                .orElse("");
        return switch (kind) {
            case "file" -> rename(entry, "file", "path");
            case "project" -> rename(entry, "folder", "path");
            default -> entry; // an unknown kind stays as it is
        };
    }

    private static <T> Dynamic<T> rename(Dynamic<T> entry, String from,
            String to) {
        Dynamic<T> value = entry.get(from);
        return value == null ? entry : entry.remove(from).set(to, value);
    }
}
// @end
