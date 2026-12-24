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
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.fix.Slf4jDataFixerContext;

import java.util.List;
import java.util.Optional;

public final class CheckTheme implements DataFix<JsonElement> {

    @Override
    public String name() {
        return "check-theme";
    }

    @Override
    public DataVersion fromVersion() {
        return new DataVersion(1);
    }

    @Override
    public DataVersion toVersion() {
        return new DataVersion(2);
    }

    // @start region="howto-log-warning"
    @Override
    public Dynamic<JsonElement> apply(
            TypeReference type, Dynamic<JsonElement> settings,
            DataFixerContext context) {
        Optional<String> theme = settings.getOptional("theme")
                .flatMap(value -> value.asString().result());
        if (theme.isPresent() && !List.of("dark", "light").contains(theme.get())) {
            context.warn("Unknown theme, kept as it is: {}", theme.get());
        }
        return settings;
    }
    // @end

    // @start region="howto-log-context"
    static TaggedDynamic migrate(AetherDataFixer fixer, TaggedDynamic settings,
                                 DataVersion stored) {
        DataFixerContext context = new Slf4jDataFixerContext("editor.settings");
        return fixer.update(settings, stored, fixer.currentVersion(), context);
    }
    // @end
}
