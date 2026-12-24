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

import com.google.gson.JsonElement;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.support.VisibleFields;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsMigrations;
import de.splatgames.aether.datafixers.schematools.analysis.FixCoverage;
import de.splatgames.aether.datafixers.schematools.analysis.MigrationAnalyzer;
import de.splatgames.aether.datafixers.schematools.validation.ConventionRules;
import de.splatgames.aether.datafixers.schematools.validation.SchemaValidator;
import de.splatgames.aether.datafixers.schematools.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsSchemasTest {

    // @start region="howto-validate-schemas"
    @Test
    void schemasAreComplete() {
        ValidationResult result = SchemaValidator.forBootstrap(
                new SettingsMigrations())
                .validateStructure()
                .validateConventions()
                .withConventions(ConventionRules.RELAXED)
                .validate();

        assertThat(result.issues()).isEmpty();
    }
    // @end

    private final DataFixerBootstrap migrations = VisibleFields.of(new FixedMigrations());

    // @start region="howto-test-coverage"
    @Test
    void everyChangeOfTheSettingsHasAFix() {
        FixCoverage coverage = MigrationAnalyzer.forBootstrap(migrations)
                .from(1)
                .to(2)
                .includeFieldLevel(true)
                .analyzeCoverage();

        assertThat(coverage.gapsForType(new TypeReference("settings"))).isEmpty();
    }
    // @end

    private static final class FixedMigrations implements DataFixerBootstrap {

        @Override
        public void registerSchemas(SchemaRegistry schemas) {
            new EditorMigrations().registerSchemas(schemas);
        }

        @Override
        public void registerFixes(FixRegistrar fixes) {
            fixes.register(new TypeReference("settings"), new RenameTheme<JsonElement>());
        }
    }
}
