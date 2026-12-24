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

package de.splatgames.aether.datafixers.examples.docs.quickstart;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuickstartTest {

    @Test
    void printsTheMigratedSettings() throws Exception {
        assertThat(DocsFiles.output(() -> LoadOldSettings.main(new String[0])))
                .isEqualToIgnoringNewLines(DocsFiles.text("quickstart/output.txt"));
    }

    @Test
    void theOldDataOnThePageIsTheOldDataInTheProgram() {
        assertThat(DocsFiles.text("quickstart/old.json").trim())
                .isEqualTo("{\"colorScheme\":\"dark\",\"fontSize\":14}");
    }

    @Test
    void dataOfTheCurrentVersionStaysAsItIs() {
        String old = DocsFiles.text("quickstart/old.json").trim();
        assertThat(update(old, 2)).isEqualTo(old);
    }

    @Test
    void aFileWithoutTheFieldStaysAsItIs() {
        assertThat(update("{\"fontSize\":14}", 1)).isEqualTo("{\"fontSize\":14}");
    }

    private static String update(String json, int version) {
        JsonElement old = JsonParser.parseString(json);
        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(new DataVersion(2), new LoadOldSettings.SettingsMigrations());
        return fixer.update(new TaggedDynamic(LoadOldSettings.SETTINGS, new Dynamic<>(GsonOps.INSTANCE, old)),
                new DataVersion(version), new DataVersion(2)).value().value().toString();
    }
}
