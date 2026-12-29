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

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.core.AetherDataFixer;

public final class PrintReport {

    private PrintReport() {
    }

    // @start region="howto-report"
    public static void print(AetherDataFixer fixer, TaggedDynamic settings,
                             int storedVersion) {
        DiagnosticContext context = DiagnosticContext.create(
                DiagnosticOptions.builder().prettyPrintSnapshots(false).build());
        fixer.update(settings, new DataVersion(storedVersion),
                fixer.currentVersion(), context);

        MigrationReport report = context.getReport();
        System.out.println("Fixes for \"" + report.type().getId() + "\": "
                + report.fixCount());
        for (FixExecution fix : report.fixExecutions()) {
            System.out.println(fix.fixName());
            System.out.println("  before: " + fix.beforeSnapshot());
            System.out.println("  after:  " + fix.afterSnapshot());
        }
    }
    // @end
}
