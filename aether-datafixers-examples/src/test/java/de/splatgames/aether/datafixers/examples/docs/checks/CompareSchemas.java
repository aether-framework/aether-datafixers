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

package de.splatgames.aether.datafixers.examples.docs.checks;

import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.schematools.diff.SchemaDiff;
import de.splatgames.aether.datafixers.schematools.diff.SchemaDiffer;
import de.splatgames.aether.datafixers.schematools.diff.TypeDiff;

public final class CompareSchemas {

    private CompareSchemas() {
    }

    // @start region="howto-compare-schemas"
    public static void print(Schema oldSchema, Schema newSchema) {
        SchemaDiff diff = SchemaDiffer.compare(oldSchema, newSchema)
                .includeFieldLevel(true)
                .diff();

        diff.addedTypes()
                .forEach(type -> System.out.println("New type: " + type.getId()));
        diff.removedTypes()
                .forEach(type -> System.out.println("Removed: " + type.getId()));
        for (TypeDiff type : diff.typeDiffs().values()) {
            System.out.println("Changed type: " + type.reference().getId());
            type.removedFields()
                    .forEach(field -> System.out.println("  " + field));
            type.addedFields()
                    .forEach(field -> System.out.println("  " + field));
            type.modifiedFields()
                    .forEach(field -> System.out.println("  " + field));
        }
    }
    // @end
}
