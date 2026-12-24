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

import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.schematools.analysis.CoverageGap;
import de.splatgames.aether.datafixers.schematools.analysis.FixCoverage;
import de.splatgames.aether.datafixers.schematools.analysis.MigrationAnalyzer;

public final class FindMissingFixes {

    private FindMissingFixes() {
    }

    // @start region="howto-find-missing-fixes"
    public static void print(DataFixerBootstrap migrations) {
        FixCoverage coverage = MigrationAnalyzer.forBootstrap(migrations)
                .from(1)
                .to(2)
                .includeFieldLevel(true)
                .analyzeCoverage();

        for (CoverageGap gap : coverage.gaps()) {
            System.out.println(gap.type().getId() + ", version "
                    + gap.sourceVersion().getVersion() + " to "
                    + gap.targetVersion().getVersion() + ": "
                    + gap.reason().description());
        }
    }
    // @end
}
