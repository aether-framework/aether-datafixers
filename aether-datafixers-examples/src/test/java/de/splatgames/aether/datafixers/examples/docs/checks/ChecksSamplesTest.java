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

import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.VisibleFields;
import de.splatgames.aether.datafixers.schematools.validation.ConventionRules;
import de.splatgames.aether.datafixers.schematools.validation.SchemaValidator;
import de.splatgames.aether.datafixers.schematools.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class ChecksSamplesTest {

    @Test
    void showsAddedRemovedAndChangedFields() throws Exception {
        Schema oldSchema = VisibleFields.of(new EditorSchemaV1());
        Schema newSchema = VisibleFields.of(new EditorSchemaV2());

        assertThat(DocsFiles.output(() -> CompareSchemas.print(oldSchema, newSchema)))
                .isEqualTo(DocsFiles.text("checks/compare-output.txt"));
    }

    @Test
    void findsTheChangeWithoutAFix() throws Exception {
        DataFixerBootstrap migrations = VisibleFields.of(new EditorMigrations());

        assertThat(DocsFiles.output(() -> FindMissingFixes.print(migrations)))
                .isEqualTo(DocsFiles.text("checks/missing-fixes-output.txt"));
    }

    @Test
    void printsTheWrongName() throws Exception {
        assertThat(DocsFiles.output(() -> PrintIssues.print(new UnfinishedMigrations())))
                .isEqualTo(DocsFiles.text("checks/name-issues-output.txt"));
    }

    @Test
    void reportsTheIssuesOfAllChecks() {
        ConventionRules names = ConventionRules.builder()
                .typeNamePattern(Pattern.compile("[a-z]+"))
                .treatViolationsAsErrors(true)
                .build();
        ValidationResult result = SchemaValidator
                .forBootstrap(VisibleFields.of(new UnfinishedMigrations()))
                .validateAll().withConventions(names).validate();

        // The order of the warnings is not defined.
        assertThat(result.issues()).extracting(Object::toString)
                .containsExactlyInAnyOrderElementsOf(
                        DocsFiles.text("checks/issues-output.txt").lines().toList());
    }

    /** The bootstrap of the page with one more type, whose name breaks the rule. */
    private static final class UnfinishedMigrations implements DataFixerBootstrap {

        @Override
        public void registerSchemas(SchemaRegistry schemas) {
            schemas.register(new EditorSchemaV1());
            schemas.register(new SchemaWithBadName());
        }

        @Override
        public void registerFixes(FixRegistrar fixes) {
            new EditorMigrations().registerFixes(fixes);
        }
    }

    private static final class SchemaWithBadName extends Schema {

        private SchemaWithBadName() {
            super(2, new EditorSchemaV2());
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }

        @Override
        protected void registerTypes() {
            registerType(new TypeReference("Recent_Files"), DSL.remainder());
        }
    }
}
