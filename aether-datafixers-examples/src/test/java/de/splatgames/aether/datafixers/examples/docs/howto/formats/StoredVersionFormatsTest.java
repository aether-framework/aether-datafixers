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

package de.splatgames.aether.datafixers.examples.docs.howto.formats;

import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameThemeRule;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The version is read from the file and written back, in every format. */
class StoredVersionFormatsTest {

    @Test
    void snakeYaml() {
        AetherDataFixer fixer = fixer(SnakeYamlOps.INSTANCE);

        String saved = SnakeYamlFile.migrateFile(fixer, "version: 1\ncolorScheme: dark\nlastFile: null\n");

        assertThat(saved).isEqualTo("version: 2\nlastFile: null\ntheme: dark\n");
        assertThat(SnakeYamlFile.migrateFile(fixer, saved)).isEqualTo(saved);
        assertThatThrownBy(() -> SnakeYamlFile.migrateFile(fixer, "colorScheme: dark"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("No version in the file");
        assertThatThrownBy(() -> SnakeYamlFile.migrateFile(fixer, "version: 3"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void snakeYamlKeepsDatesAsText() {
        String text = "version: 1\nsince: 2024-01-02\nchanged: 2024-01-02T10:00:00Z\nquoted: \"2024-01-02\"\n"
                + "days:\n- 2024-01-03\nlimits:\n  until: 2024-01-04\ncolorScheme: dark\n";

        assertThat(SnakeYamlFile.migrateFile(fixer(SnakeYamlOps.INSTANCE), text))
                .isEqualTo("version: 2\nsince: 2024-01-02\nchanged: 2024-01-02T10:00:00Z\nquoted: 2024-01-02\n"
                        + "days:\n- 2024-01-03\nlimits:\n  until: 2024-01-04\ntheme: dark\n");
    }

    @Test
    void jacksonJson() throws Exception {
        AetherDataFixer fixer = fixer(JacksonJsonOps.INSTANCE);

        String saved = JacksonJsonFile.migrateFile(fixer, "{\"version\":1,\"colorScheme\":\"dark\"}");

        assertThat(saved).isEqualToIgnoringNewLines("{\n  \"version\" : 2,\n  \"theme\" : \"dark\"\n}");
        assertThat(JacksonJsonFile.migrateFile(fixer, saved)).isEqualTo(saved);
        assertThatThrownBy(() -> JacksonJsonFile.migrateFile(fixer, "{\"colorScheme\":\"dark\"}"))
                .isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> JacksonJsonFile.migrateFile(fixer, "{\"version\":3}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void jacksonYaml() throws Exception {
        AetherDataFixer fixer = fixer(JacksonYamlOps.INSTANCE);

        String saved = JacksonYamlFile.migrateFile(fixer, "version: 1\ncolorScheme: dark\n");

        assertThat(saved).isEqualTo("---\nversion: 2\ntheme: \"dark\"\n");
        assertThat(JacksonYamlFile.migrateFile(fixer, saved)).isEqualTo(saved);
        assertThatThrownBy(() -> JacksonYamlFile.migrateFile(fixer, "colorScheme: dark"))
                .isInstanceOf(NumberFormatException.class);
    }

    @Test
    void toml() throws Exception {
        AetherDataFixer fixer = fixer(JacksonTomlOps.INSTANCE);

        String saved = TomlFile.migrateFile(fixer, "version = 1\ncolorScheme = 'dark'\n");

        assertThat(saved).isEqualTo("version = 2\ntheme = 'dark'\n");
        assertThat(TomlFile.migrateFile(fixer, saved)).isEqualTo(saved);
        assertThatThrownBy(() -> TomlFile.migrateFile(fixer, "colorScheme = 'dark'"))
                .isInstanceOf(NumberFormatException.class);
    }

    @Test
    void xml() throws Exception {
        AetherDataFixer fixer = fixer(JacksonXmlOps.INSTANCE);

        String saved = XmlFile.migrateFile(fixer,
                "<settings version=\"1\"><colorScheme>dark</colorScheme></settings>");

        assertThat(saved).isEqualToIgnoringNewLines(
                "<settings>\n  <version>2</version>\n  <theme>dark</theme>\n</settings>\n");
        assertThat(XmlFile.migrateFile(fixer, saved)).isEqualTo(saved);
        assertThatThrownBy(() -> XmlFile.migrateFile(fixer,
                "<settings><colorScheme>dark</colorScheme></settings>"))
                .isInstanceOf(NumberFormatException.class);
    }

    private static AetherDataFixer fixer(DynamicOps<?> ops) {
        return DocsMigrations.fixer(schemas -> new RenameThemeRule(schemas, ops));
    }
}
