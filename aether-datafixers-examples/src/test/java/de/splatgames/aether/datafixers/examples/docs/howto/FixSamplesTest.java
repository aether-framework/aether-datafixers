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

import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class FixSamplesTest {

    static Stream<Arguments> samples() {
        return Stream.of(
                arguments("add-field-before.json",
                        "add-field-after.json",
                        fix(AddLanguage::new)),
                arguments("add-field-existing-before.json",
                        "add-field-existing-after.json",
                        fix(AddLanguage::new)),
                arguments("rename-field-before.json",
                        "rename-field-after.json",
                        fix(RenameColorScheme::new)),
                arguments("rename-field-missing-before.json",
                        "rename-field-missing-after.json",
                        fix(RenameColorScheme::new)),
                arguments("rename-fields-before.json",
                        "rename-fields-after.json",
                        fix(RenameEditorFields::new)),
                arguments("batch-before.json",
                        "batch-after.json",
                        fix(UpdateEditorFields::new)),
                arguments("remove-field-before.json",
                        "remove-field-after.json",
                        fix(RemoveTelemetryId::new)),
                arguments("remove-field-missing-before.json",
                        "remove-field-missing-after.json",
                        fix(RemoveTelemetryId::new)),
                arguments("remove-fields-before.json",
                        "remove-fields-after.json",
                        fix(RemoveTelemetryFields::new)),
                arguments("change-type-before.json",
                        "change-type-after.json",
                        fix(FontSizeToNumber::new)),
                arguments("change-type-unexpected-before.json",
                        "change-type-unexpected-after.json",
                        fix(FontSizeToNumber::new)),
                arguments("transform-value-before.json",
                        "transform-value-after.json",
                        fix(ZoomToFactor::new)),
                arguments("transform-value-unexpected-before.json",
                        "transform-value-unexpected-after.json",
                        fix(ZoomToFactor::new)),
                arguments("typed-helper-before.json",
                        "typed-helper-after.json",
                        fix(TrimAuthor::new)),
                arguments("typed-helper-missing-before.json",
                        "typed-helper-missing-after.json",
                        fix(TrimAuthor::new)),
                arguments("compute-field-before.json",
                        "compute-field-after.json",
                        fix(AddLineHeight::new)),
                arguments("compute-field-missing-before.json",
                        "compute-field-missing-after.json",
                        fix(AddLineHeight::new)),
                arguments("compute-field-existing-before.json",
                        "compute-field-existing-after.json",
                        fix(AddLineHeight::new)),
                arguments("move-field-before.json",
                        "move-field-after.json",
                        fix(MoveFontSize::new)),
                arguments("move-field-missing-before.json",
                        "move-field-missing-after.json",
                        fix(MoveFontSize::new)),
                arguments("copy-field-before.json",
                        "copy-field-after.json",
                        fix(CopyTheme::new)),
                arguments("group-fields-before.json",
                        "group-fields-after.json",
                        fix(GroupWindowFields::new)),
                arguments("group-fields-partial-before.json",
                        "group-fields-partial-after.json",
                        fix(GroupWindowFields::new)),
                arguments("flatten-field-before.json",
                        "flatten-field-after.json",
                        fix(FlattenWindow::new)),
                arguments("flatten-field-unexpected-before.json",
                        "flatten-field-unexpected-after.json",
                        fix(FlattenWindow::new)),
                arguments("split-field-before.json",
                        "split-field-after.json",
                        fix(SplitFont::new)),
                arguments("split-field-unexpected-before.json",
                        "split-field-unexpected-after.json",
                        fix(SplitFont::new)),
                arguments("merge-fields-before.json",
                        "merge-fields-after.json",
                        fix(MergeAuthorName::new)),
                arguments("merge-fields-missing-before.json",
                        "merge-fields-missing-after.json",
                        fix(MergeAuthorName::new)),
                arguments("nested-fields-before.json",
                        "nested-fields-after.json",
                        fix(UpdateWindow::new)),
                arguments("nested-fields-missing-before.json",
                        "nested-fields-missing-after.json",
                        fix(UpdateWindow::new)),
                arguments("list-entries-before.json",
                        "list-entries-after.json",
                        fix(RenameAccountMail::new)),
                arguments("list-entries-unexpected-before.json",
                        "list-entries-unexpected-after.json",
                        fix(RenameAccountMail::new)),
                arguments("entries-by-kind-before.json",
                        "entries-by-kind-after.json",
                        fix(UpdatePanels::new)),
                arguments("combine-seq-before.json",
                        "combine-seq-after.json",
                        fix(SeqStopsAtProfile::new)),
                arguments("combine-try-once-before.json",
                        "combine-try-once-after.json",
                        fix(SeqWithTryOnce::new)),
                arguments("combine-seq-all-before.json",
                        "combine-seq-all-after.json",
                        fix(SeqAllSkipsProfile::new)),
                arguments("if-field-equals-before.json",
                        "if-field-equals-after.json",
                        fix(ReplaceClassicTheme::new)),
                arguments("if-field-equals-other-before.json",
                        "if-field-equals-other-after.json",
                        fix(ReplaceClassicTheme::new)),
                arguments("condition-before.json",
                        "condition-after.json",
                        fix(LimitFontSize::new)),
                arguments("condition-other-before.json",
                        "condition-other-after.json",
                        fix(LimitFontSize::new)),
                arguments("finder-before.json",
                        "finder-after.json",
                        fix(WidenWindow::new)),
                arguments("finder-missing-before.json",
                        "finder-missing-after.json",
                        fix(WidenWindow::new)),
                arguments("own-rule-before.json",
                        "own-rule-after.json",
                        fix(UseOwnRule::new)));
    }

    private static Function<SchemaRegistry, DataFix<?>> fix(
            Function<SchemaRegistry, DataFix<?>> constructor) {
        return constructor;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("samples")
    void migratesTheDataShownOnThePage(String before, String after,
                                       Function<SchemaRegistry, DataFix<?>> fix) {
        assertThat(DocsMigrations.migrate(fix, DocsFiles.text("howto/" + before)))
                .isEqualTo(DocsFiles.text("howto/" + after));
    }
}
