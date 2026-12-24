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

/** Rules of an application, built from the ready-made ones. */
public final class ColorRules {

    private ColorRules() {
    }

    // @start region="own-rule-color"
    public static <T> TypeRewriteRule addHash(
            DynamicOps<T> ops, String field) {
        return Rules.transformField(ops, field, ColorRules::withHash);
    }

    private static <T> Dynamic<T> withHash(Dynamic<T> color) {
        return color.asString().result()
                .filter(text -> text.matches("[0-9a-fA-F]{6}"))
                .map(text -> color.createString("#" + text))
                .orElse(color); // no color in the old form: keep it
    }
    // @end

    // @start region="own-rule-condition"
    public static <T> TypeRewriteRule requireText(
            DynamicOps<T> ops, String field) {
        return (type, input) -> {
            boolean isText = input.encode(ops).result()
                    .map(data -> data.get(field))
                    .filter(Dynamic::isString)
                    .isPresent();
            return isText ? Optional.of(input) : Optional.empty();
        };
    }
    // @end
}
