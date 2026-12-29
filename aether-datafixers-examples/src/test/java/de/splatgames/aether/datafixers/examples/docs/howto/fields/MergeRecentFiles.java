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
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

// @start region="howto-fields-merge-lists"
public final class MergeRecentFiles<T> implements DataFix<T> {
    @Override public String name() { return "merge-recent-files"; }
    @Override public DataVersion fromVersion() { return new DataVersion(1); }
    @Override public DataVersion toVersion() { return new DataVersion(2); }

    @Override
    public Dynamic<T> apply(TypeReference type, Dynamic<T> settings,
                            DataFixerContext context) {
        Optional<List<Dynamic<T>>> paths = list(settings, "recent");
        if (paths.isEmpty()) {
            return settings; // no list of files, nothing to merge
        }
        List<Dynamic<T>> lines = list(settings, "lines").orElse(List.of());
        List<Dynamic<T>> files = new ArrayList<>();
        for (Dynamic<T> path : paths.get()) {
            int i = files.size();
            Dynamic<T> file = settings.emptyMap().set("path", path);
            files.add(i < lines.size() ? file.set("line", lines.get(i)) : file);
        }
        return settings.remove("lines")
                .set("recent", settings.createList(files.stream()));
    }

    private Optional<List<Dynamic<T>>> list(Dynamic<T> data, String field) {
        return data.getOptional(field)
                .flatMap(value -> value.asListStream().result())
                .map(Stream::toList);
    }
}
// @end
