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

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.fix.Slf4jDataFixerContext;
import de.splatgames.aether.datafixers.examples.docs.howto.CheckTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.NormalizeTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.SeqStopsAtProfile;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiagnosticsSamplesTest {

    private static final DataVersion V1 = new DataVersion(1);
    private static final DataVersion V2 = new DataVersion(2);

    @Test
    void namesAFixWhoseRuleDidNotMatch() throws Exception {
        AetherDataFixer fixer = DocsMigrations.fixer(SeqStopsAtProfile::new);
        DiagnosticContext context = DiagnosticContext.create();
        fixer.update(settings(DocsFiles.text("howto/combine-seq-before.json")), V1, V2, context);

        assertThat(DocsFiles.output(() -> ExplainMigration.printUnmatched(context.getReport())))
                .isEqualTo(DocsFiles.text("howto/test/unmatched-output.txt"));
    }

    @Test
    void namesTheFixThatFailedAndItsInput() throws Exception {
        AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new NormalizeTheme());

        assertThat(DocsFiles.output(() -> assertThatThrownBy(
                () -> ExplainMigration.migrate(fixer, settings("{\"theme\":7}"), 1))
                .isInstanceOf(FixException.class)))
                .isEqualTo(DocsFiles.text("howto/test/report-failure-output.txt"));
    }

    @Test
    void sendsTheMessagesOfAFixToTheLogger() {
        AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new CheckTheme());
        TaggedDynamic settings = settings("{\"theme\":\"solarized\"}");

        assertThat(errorOutput(() -> fixer.update(
                settings, V1, V2, new Slf4jDataFixerContext("editor.settings"))))
                .isEqualTo(DocsFiles.text("howto/test/log-context-output.txt"));
        assertThat(errorOutput(() -> fixer.update(settings, V1, V2)))
                .isEqualTo("[WARN] Unknown theme, kept as it is: solarized\n");
    }

    @Test
    void logsWhatTheMigrationDid() {
        AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new CheckTheme());
        TaggedDynamic settings = settings("{\"theme\":\"solarized\"}");

        assertThat(errorOutput(() -> LogMigration.migrate(fixer, settings, V1)))
                .isEqualTo(DocsFiles.text("howto/test/log-migration-output.txt"));
        assertThat(errorOutput(() -> LogMigration.migrate(fixer, settings, V2))).isEmpty();
    }

    private static TaggedDynamic settings(String json) {
        return new TaggedDynamic(DocsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
    }

    private static String errorOutput(Runnable program) {
        PrintStream original = System.err;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            System.setErr(capture);
            program.run();
        } finally {
            System.setErr(original);
        }
        return bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
