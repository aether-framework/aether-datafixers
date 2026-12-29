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

package de.splatgames.aether.datafixers.examples.docs.howto.test;

import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticOptions;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.diagnostic.MigrationReport;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public final class LogMigration {

    // @start region="howto-log-migration"
    private static final Logger LOG = LoggerFactory.getLogger("editor.settings");

    static TaggedDynamic migrate(AetherDataFixer fixer, TaggedDynamic settings,
                                 DataVersion stored) {
        if (stored.equals(fixer.currentVersion())) {
            return settings;
        }
        DiagnosticContext context =
                DiagnosticContext.create(DiagnosticOptions.minimal());
        TaggedDynamic current = fixer.update(
                settings, stored, fixer.currentVersion(), context);

        MigrationReport report = context.getReport();
        List<String> fixes = report.fixExecutions().stream()
                .map(FixExecution::fixName).toList();
        LOG.info("Settings migrated from version {} to {} by {}",
                stored.getVersion(), report.toVersion().getVersion(), fixes);
        report.warnings().forEach(warning -> LOG.warn("Settings: {}", warning));
        return current;
    }
    // @end

    private LogMigration() {
    }
}
