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

package de.splatgames.aether.datafixers.examples.docs.howto.rename;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class RenameSamplesTest {

    @Test
    void theRegisteredFixRenamesTheField() {
        assertThat(rename(DocsFiles.text("howto/rename-field-before.json")))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/rename-field-after.json")));
    }

    @Test
    void theRunMethodPrintsTheResult() throws Exception {
        assertThat(DocsFiles.output(() ->
                RunRename.printMigrated(DocsFiles.text("howto/rename-field-before.json"))))
                .isEqualTo(DocsFiles.text("howto/rename/run-output.txt"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"fontSize\":14}      | {\"fontSize\":14}",
            "{\"colorScheme\":null} | {\"theme\":null}",
            "{\"colorScheme\":3}    | {\"theme\":3}",
            "{\"colorscheme\":\"dark\"} | {\"colorscheme\":\"dark\"}",
            "{\"ui\":{\"colorScheme\":\"dark\"}} | {\"ui\":{\"colorScheme\":\"dark\"}}"
    })
    void handlesOtherInputAsTheTableSays(String before, String after) {
        assertThat(rename(before)).isEqualTo(JsonParser.parseString(after));
    }

    @Test
    void theNewFieldWinsWhenBothExist() {
        assertThat(migrate(RenameUnlessPresent::new, DocsFiles.text("howto/rename/both-names-before.json")))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/rename/both-names-after.json")));
        assertThat(migrate(RenameUnlessPresent::new, DocsFiles.text("howto/rename-field-before.json")))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/rename-field-after.json")));
    }

    @Test
    void aNewFieldThatIsNullWinsToo() {
        TaggedDynamic old = new TaggedDynamic(DocsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{'colorScheme':'dark','theme':null}")));
        assertThat(DocsMigrations.fixer(RenameUnlessPresent::new)
                .update(old, new DataVersion(1), new DataVersion(2)).value().value())
                .isEqualTo(JsonParser.parseString("{'theme':null}"));
    }

    private static Object rename(String json) {
        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(SettingsMigrations.CURRENT, new SettingsMigrations());
        TaggedDynamic old = new TaggedDynamic(SettingsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
        return fixer.update(old, new DataVersion(1), fixer.currentVersion()).value().value();
    }

    private static Object migrate(Function<SchemaRegistry, DataFix<?>> fix, String json) {
        return JsonParser.parseString(DocsMigrations.migrate(fix, json));
    }
}
