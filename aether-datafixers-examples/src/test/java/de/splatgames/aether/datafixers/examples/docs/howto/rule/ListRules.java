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

package de.splatgames.aether.datafixers.examples.docs.howto.rule;

import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;

import java.util.Optional;

public final class ListRules {

    private ListRules() {
    }

    // @start region="own-rule-list"
    public static <T> TypeRewriteRule renameInEntries(
            DynamicOps<T> ops, String list, String oldName, String newName) {
        return Rules.transformField(ops, list,
                value -> renameAll(value, oldName, newName));
    }

    private static <T> Dynamic<T> renameAll(
            Dynamic<T> list, String oldName, String newName) {
        return list.asListStream()
                .map(entries -> list.createList(
                        entries.map(entry -> rename(entry, oldName, newName))))
                .orElse(list); // not a list: keep it
    }

    private static <T> Dynamic<T> rename(
            Dynamic<T> entry, String oldName, String newName) {
        Dynamic<T> value = entry.get(oldName);
        if (value == null || entry.has(newName)) {
            return entry; // nothing to rename, or the new name is taken
        }
        return entry.remove(oldName).set(newName, value);
    }
    // @end

    // @start region="own-rule-condition"
    public static <T> TypeRewriteRule requireList(DynamicOps<T> ops, String field) {
        return (type, input) -> {
            boolean isList = input.encode(ops).result()
                    .map(data -> data.get(field))
                    .filter(Dynamic::isList)
                    .isPresent();
            return isList ? Optional.of(input) : Optional.empty();
        };
    }
    // @end
}
