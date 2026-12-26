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

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameColorScheme;
import de.splatgames.aether.datafixers.examples.docs.howto.SeqStopsAtProfile;
import de.splatgames.aether.datafixers.examples.docs.howto.UpdateWindow;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExplainMigrationTest {

    private static final String OLD = "{\"colorScheme\":\"dark\",\"telemetryId\":\"a81f\"}";

    @Test
    void tellsTheCausesOfUnchangedDataApart() throws Exception {
        AetherDataFixer rename = DocsMigrations.fixer(RenameColorScheme::new);
        AetherDataFixer sequence = DocsMigrations.fixer(SeqStopsAtProfile::new);
        assertThat(DocsFiles.output(() -> {
            ExplainMigration.explain(rename, data("settings", OLD), 1, 2);
            ExplainMigration.explain(rename, data("Settings", OLD), 1, 2);
            ExplainMigration.explain(rename, data("settings", "{\"colorscheme\":\"dark\"}"), 1, 2);
            ExplainMigration.explain(sequence, data("settings", OLD), 1, 2);
        })).isEqualTo(DocsFiles.text("howto/trouble/explain-output.txt"));
    }

    @Test
    void equalVersionsHaveNoFixes() throws Exception {
        AetherDataFixer rename = DocsMigrations.fixer(RenameColorScheme::new);
        assertThat(DocsFiles.output(() -> ExplainMigration.explain(rename, data("settings", OLD), 2, 2)))
                .isEqualTo("settings from 2 to 2: 0 fixes\n");
    }

    @Test
    void aReplacedValueAndAnUnmatchedRuleGiveAWarning() {
        assertThat(warnings(DocsMigrations.fixer(RenameColorScheme::new),
                "{\"colorScheme\":\"dark\",\"theme\":\"light\"}"))
                .containsExactly(DocsFiles.text("howto/trouble/replaced-warning.txt").strip());
        assertThat(warnings(DocsMigrations.fixer(SeqStopsAtProfile::new), OLD)).singleElement().asString()
                .startsWith("Fix 'seq-stops-at-profile' (1 -> 2) did not change the data of type 'settings': "
                        + "its rule did not match");
        assertThat(warnings(DocsMigrations.fixer(UpdateWindow::new), "{\"window\":\"max\"}"))
                .contains("addFieldAt(window.maximized): nothing was changed, "
                        + "because 'window' is a text and not an object");
    }

    private static List<String> warnings(AetherDataFixer fixer, String json) {
        DiagnosticContext context = DiagnosticContext.create();
        fixer.update(data("settings", json), new DataVersion(1), new DataVersion(2), context);
        return context.getReport().warnings();
    }

    private static TaggedDynamic data(String type, String json) {
        return new TaggedDynamic(new TypeReference(type),
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
    }
}
