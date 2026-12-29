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

package de.splatgames.aether.datafixers.examples.docs.howto.trouble;

// @start region="trouble-explain-imports"
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
// @end

public final class ExplainMigration {

    private ExplainMigration() {
    }

    // @start region="trouble-explain"
    static void explain(AetherDataFixer fixer, TaggedDynamic data,
                        int from, int to) {
        DiagnosticContext context = DiagnosticContext.create(
                DiagnosticOptions.builder().maxSnapshotLength(0).build());
        fixer.update(data, new DataVersion(from), new DataVersion(to), context);

        MigrationReport report = context.getReport();
        System.out.println(data.type().getId() + " from " + from + " to " + to
                + ": " + report.fixCount() + " fixes");
        for (FixExecution fix : report.fixExecutions()) {
            System.out.println("  " + fix.fixName() + ": " + effect(fix));
        }
    }

    private static String effect(FixExecution fix) {
        if (!fix.beforeSnapshot().equals(fix.afterSnapshot())) {
            return "changed the data";
        }
        return fix.matchedRuleCount() < fix.ruleCount()
                ? "its rule did not match"
                : "found nothing to change";
    }
    // @end
}
