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

package de.splatgames.aether.datafixers.examples.docs.types;

import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;

import java.util.Map;

public final class EditorTypes {

    private EditorTypes() {
    }

    // @start region="howto-dsl-fields"
    static TypeTemplate window() {
        return DSL.and(
                DSL.field("width", DSL.intType()),
                DSL.field("height", DSL.intType()),
                DSL.optionalField("title", DSL.string()));
    }
    // @end

    // @start region="howto-dsl-nested"
    static TypeTemplate settings() {
        return DSL.and(
                DSL.field("theme", DSL.string()),
                DSL.field("window", window()),
                DSL.field("recent", DSL.list(DSL.string())));
    }
    // @end

    // @start region="howto-dsl-kinds"
    static TypeTemplate panel() {
        return DSL.taggedChoice("kind", Map.of(
                "terminal", DSL.field("shell", DSL.string()),
                "preview", DSL.field("live", DSL.bool())));
    }
    // @end

    // @start region="howto-dsl-check"
    static void check(TypeTemplate template, Dynamic<?> data) {
        Type<?> type = template.apply(TypeFamily.empty());
        type.read(data).ifError(message ->
                System.out.println("Does not match: " + message));
    }
    // @end
}
