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

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.exception.FixException;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsMigrations;
import de.splatgames.aether.datafixers.testkit.context.RecordingContext;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportSamplesTest {

    @Test
    void printsTheFixesThatRan() throws Exception {
        assertThat(DocsFiles.output(() -> PrintReport.print(fixer(), data("settings"), 2)))
                .isEqualTo(DocsFiles.text("howto/report-output.txt"));
    }

    @Test
    void aWrongTypeNameRunsNoFix() throws Exception {
        assertThat(DocsFiles.output(() -> PrintReport.print(fixer(), data("Settings"), 2)))
                .isEqualTo(DocsFiles.text("howto/report-wrong-type-output.txt"));
    }

    @Test
    void aFixReportsAnUnknownTheme() {
        TaggedDynamic settings = json("settings", "{\"theme\":\"solarized\"}");
        RecordingContext context = new RecordingContext();

        AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new CheckTheme());
        fixer.update(settings, new DataVersion(1), new DataVersion(2), context);

        assertThat(context.hasWarn("Unknown theme")).isTrue();
        assertThat(CheckTheme.migrate(fixer, settings, new DataVersion(1))).isEqualTo(settings);
    }

    @Test
    void aStrictFixStopsAtAnUnexpectedValue() {
        TaggedDynamic settings = json("settings", "{\"theme\":7}");
        AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new NormalizeTheme());

        assertThatThrownBy(() -> fixer.update(settings, new DataVersion(1), new DataVersion(2)))
                .isInstanceOfSatisfying(FixException.class,
                        e -> assertThat(e.getFixName()).isEqualTo("normalize-theme"))
                .hasRootCauseMessage("Not a string: number");
    }

    private static AetherDataFixer fixer() {
        return new DataFixerRuntimeFactory()
                .create(SettingsMigrations.CURRENT, new SettingsMigrations());
    }

    private static TaggedDynamic data(String type) {
        return json(type, DocsFiles.text("howto/report-before.json"));
    }

    private static TaggedDynamic json(String type, String text) {
        return new TaggedDynamic(new TypeReference(type),
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(text)));
    }
}
