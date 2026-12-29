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

import de.splatgames.aether.datafixers.examples.docs.howto.rename.SettingsMigrations;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

// @start region="howto-test-rule-fix-imports"
import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.fix.DataFixer;
import de.splatgames.aether.datafixers.core.fix.DataFixerBuilder;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.testkit.TestData;
import de.splatgames.aether.datafixers.testkit.harness.MigrationTester;
import org.junit.jupiter.api.Test;
// @end

class RenameColorSchemeTest {

    // @start region="howto-test-rule-fix"
    @Test
    void renamesTheColorScheme() {
        Dynamic<JsonElement> old = TestData.gson().object()
                .put("colorScheme", "dark")
                .put("fontSize", 14)
                .build();
        Dynamic<JsonElement> expected = TestData.gson().object()
                .put("theme", "dark")
                .put("fontSize", 14)
                .build();

        MigrationTester.<JsonElement>forFixer(fixer())
                .forType(SettingsMigrations.SETTINGS)
                .withInput(old)
                .from(1)
                .to(2)
                .expectOutput(expected)
                .verify();
    }
    // @end

    // @start region="howto-test-rule-fix-missing"
    @Test
    void keepsSettingsWithoutAColorScheme() {
        Dynamic<JsonElement> old = TestData.gson().object()
                .put("fontSize", 14)
                .build();

        MigrationTester.<JsonElement>forFixer(fixer())
                .forType(SettingsMigrations.SETTINGS)
                .withInput(old)
                .from(1)
                .to(2)
                .expectOutput(old)
                .verify();
    }
    // @end

    @Test
    void aWrongExpectationShowsBothSides() {
        MigrationTester<JsonElement> test = MigrationTester.<JsonElement>forFixer(fixer())
                .forType(SettingsMigrations.SETTINGS)
                .withInput(TestData.gson().object()
                        .put("colorScheme", "dark").put("fontSize", 14).build())
                .from(1)
                .to(2)
                .expectOutput(TestData.gson().object()
                        .put("theme", "light").put("fontSize", 14).build());

        assertThatThrownBy(test::verify)
                .hasToString("java.lang.AssertionError: "
                        + DocsFiles.text("howto/test/failure-wrong-theme.txt").stripTrailing()
                        .replace("\n", System.lineSeparator()));
    }

    // @start region="howto-test-rule-fixer"
    private static DataFixer fixer() {
        SettingsMigrations migrations = new SettingsMigrations();
        migrations.registerSchemas(new SimpleSchemaRegistry());

        DataFixerBuilder fixes = new DataFixerBuilder(SettingsMigrations.CURRENT);
        migrations.registerFixes(fixes);
        return fixes.build();
    }
    // @end
}
