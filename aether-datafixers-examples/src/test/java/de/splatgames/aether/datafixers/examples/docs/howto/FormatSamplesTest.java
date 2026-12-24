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
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FormatSamplesTest {

    private final AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new RenameTheme<>());

    @Test
    void migrateGsonJson() throws Exception {
        String before = DocsFiles.text("formats/gson-before.json");

        assertThat(MigrateGsonJson.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/gson-after.json"));
    }

    @Test
    void migrateJacksonJson() throws Exception {
        String before = DocsFiles.text("formats/jackson-before.json");

        assertThat(MigrateJacksonJson.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/jackson-after.json"));
    }

    @Test
    void migrateSnakeYaml() throws Exception {
        String before = DocsFiles.text("formats/snakeyaml-before.yml");

        assertThat(MigrateSnakeYaml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/snakeyaml-after.yml"));
    }

    @Test
    void migrateJacksonYaml() throws Exception {
        String before = DocsFiles.text("formats/jackson-yaml-before.yml");

        assertThat(MigrateJacksonYaml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/jackson-yaml-after.yml"));
    }

    @Test
    void migrateToml() throws Exception {
        String before = DocsFiles.text("formats/toml-before.toml");

        assertThat(MigrateToml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/toml-after.toml"));
    }

    @Test
    void migrateXml() throws Exception {
        String before = DocsFiles.text("formats/xml-before.xml");

        assertThat(MigrateXml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/xml-after.xml"));
    }

    @Test
    void ruleBasedFixKeepsTheFormatOfItsAdapter() throws Exception {
        AetherDataFixer yaml = DocsMigrations.fixer(
                schemas -> new RenameThemeRule(schemas, JacksonYamlOps.INSTANCE));

        String before = DocsFiles.text("formats/jackson-yaml-before.yml");
        assertThat(MigrateJacksonYaml.migrate(yaml, before))
                .isEqualTo(DocsFiles.text("formats/jackson-yaml-after.yml"));
    }

    @Test
    void convertsYamlToJson() {
        assertThat(YamlToJson.convert(DocsFiles.text("formats/convert-before.yml")))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("formats/convert-after.json")));
    }
}
