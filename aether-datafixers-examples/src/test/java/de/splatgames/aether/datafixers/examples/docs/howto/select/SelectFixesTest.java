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

package de.splatgames.aether.datafixers.examples.docs.howto.select;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.diagnostic.FixExecution;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.fix.DataFixerContext;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SelectFixesTest {

    private static final TypeReference SETTINGS = new TypeReference("settings");

    private static final Step RENAME = new Step("rename-color-scheme", 1, 2, SelectFixesTest::rename);
    private static final Step GROUP = new Step("group-window", 2, 3, SelectFixesTest::group);
    private static final Step LANGUAGE = new Step("add-language", 3, 4,
            data -> data.set("language", data.createString("en")));

    @Test
    void printsTheFixesThatRan() throws Exception {
        AetherDataFixer fixer = fixer(4, RENAME, GROUP, LANGUAGE);
        assertThat(DocsFiles.output(() -> {
            SelectFixes.printFixes(fixer, settings("{}"), 1, 4);
            SelectFixes.printFixes(fixer, settings("{}"), 3, 4);
            SelectFixes.printFixes(fixer, settings("{}"), 1, 3);
        })).isEqualTo(DocsFiles.text("howto/select/fixes-output.txt"));
    }

    @Test
    void orderDependsOnTheStartVersionAndNotOnRegistration() {
        assertThat(ran(fixer(4, LANGUAGE, GROUP, RENAME), 1, 4))
                .containsExactly("rename-color-scheme", "group-window", "add-language");
        Step second = new Step("second", 1, 2, data -> data);
        assertThat(ran(fixer(2, second, RENAME), 1, 2)).containsExactly("second", "rename-color-scheme");
    }

    @Test
    void sameVersionReturnsTheInput() {
        TaggedDynamic input = settings("{}");
        TaggedDynamic output = fixer(4, RENAME).update(input, new DataVersion(4), new DataVersion(4));
        assertThat(output.value()).isSameAs(input.value());
    }

    @Test
    void rejectsAnOlderTargetAndATargetPastTheCurrentVersion() {
        AetherDataFixer fixer = fixer(4, RENAME);
        assertThatIllegalArgumentException().isThrownBy(() ->
                fixer.update(settings("{}"), new DataVersion(5), new DataVersion(4)));
        assertThatIllegalArgumentException().isThrownBy(() ->
                fixer.update(settings("{}"), new DataVersion(1), new DataVersion(5)));
    }

    @Test
    void aFixDoesNotRunForDataPastItsStart() {
        AetherDataFixer fixer = fixer(30, step(RENAME, 10, 20), step(GROUP, 20, 30));
        TaggedDynamic current = fixer.update(settings(DocsFiles.text("howto/select/in-between-before.json")),
                new DataVersion(15), new DataVersion(30));
        assertThat(current.value().value())
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/select/in-between-after.json")));
        assertThat(ran(fixer, 5, 30)).containsExactly("rename-color-scheme", "group-window");
        assertThat(ran(fixer, 15, 30)).containsExactly("group-window");
        assertThat(warnings(fixer, SETTINGS, 15, 30)).singleElement().asString()
                .contains("no fix ran for the part from version 15 to version 20", "'rename-color-scheme' (10 -> 20)");
    }

    @Test
    void aFixFromTheInBetweenVersionAlsoRunsForOlderData() {
        AetherDataFixer fixer = fixer(30, step(RENAME, 10, 20), step(GROUP, 20, 30),
                new Step("rename-from-15", 15, 20, SelectFixesTest::rename));
        assertThat(ran(fixer, 15, 30)).containsExactly("rename-from-15", "group-window");
        assertThat(ran(fixer, 10, 30))
                .containsExactly("rename-color-scheme", "rename-from-15", "group-window");
    }

    @Test
    void aMissingStepDoesNotStopTheOthers() {
        AetherDataFixer fixer = fixer(4, RENAME, LANGUAGE);
        assertThat(ran(fixer, 1, 4)).containsExactly("rename-color-scheme", "add-language");
        assertThat(warnings(fixer, SETTINGS, 1, 4))
                .containsExactly(DocsFiles.text("howto/select/gap-warning.txt").strip());
        assertThat(warnings(fixer(4, RENAME, GROUP, LANGUAGE), SETTINGS, 1, 4)).isEmpty();
    }

    @Test
    void noWarningWithoutAnyFixAndForAStepOfAnotherType() {
        AetherDataFixer fixer = new DataFixerRuntimeFactory().create(new DataVersion(4), new DataFixerBootstrap() {
            @Override
            public void registerSchemas(SchemaRegistry schemas) {
            }

            @Override
            public void registerFixes(FixRegistrar fixes) {
                fixes.register(SETTINGS, RENAME);
                fixes.register(SETTINGS, LANGUAGE);
                fixes.register(new TypeReference("keymap"), GROUP);
            }
        });
        assertThat(warnings(fixer, SETTINGS, 1, 4)).isEmpty();
        assertThat(warnings(fixer, new TypeReference("Settings"), 1, 4)).isEmpty();
        assertThat(warnings(fixer, new TypeReference("keymap"), 1, 4)).isEmpty();
    }

    @Test
    void equalVersionsPrintNoFix() throws Exception {
        AetherDataFixer fixer = fixer(4, RENAME, GROUP, LANGUAGE);
        assertThat(DocsFiles.output(() -> SelectFixes.printFixes(fixer, settings("{}"), 4, 4)))
                .isEqualTo("from 4 to 4:\n");
    }

    @Test
    void aFixThatEndsPastTheTargetDoesNotRun() {
        AetherDataFixer fixer = fixer(3, step(RENAME, 1, 3));
        assertThat(ran(fixer, 1, 2)).isEmpty();
        assertThat(warnings(fixer, SETTINGS, 1, 2)).singleElement().asString()
                .contains("no fix ran for the part from version 1 to version 2");
    }

    @Test
    void aShortcutRunsInAdditionToTheSingleSteps() {
        Step shortcut = new Step("shortcut", 1, 3, data -> data);
        assertThat(ran(fixer(3, RENAME, GROUP, shortcut), 1, 3))
                .containsExactly("rename-color-scheme", "shortcut", "group-window");
    }

    @Test
    void aFixAddedLaterMissesSavedFilesAndANewVersionRepairsThem() {
        TaggedDynamic saved = fixer(4, GROUP, LANGUAGE)
                .update(settings("{\"colorScheme\":\"dark\"}"), new DataVersion(1), new DataVersion(4));
        TaggedDynamic again = fixer(4, RENAME, GROUP, LANGUAGE)
                .update(saved, new DataVersion(4), new DataVersion(4));
        assertThat(again.value().value())
                .isEqualTo(JsonParser.parseString("{\"colorScheme\":\"dark\",\"language\":\"en\"}"));

        AetherDataFixer repaired = fixer(5, RENAME, GROUP, LANGUAGE, step(RENAME, 4, 5));
        JsonElement expected = JsonParser.parseString("{\"theme\":\"dark\",\"language\":\"en\"}");
        assertThat(repaired.update(saved, new DataVersion(4), new DataVersion(5)).value().value()).isEqualTo(expected);
        assertThat(repaired.update(settings("{\"colorScheme\":\"dark\"}"), new DataVersion(1), new DataVersion(5))
                .value().value()).isEqualTo(expected);
    }

    @Test
    void anotherTypeNameRunsNothing() {
        DiagnosticContext context = DiagnosticContext.create();
        fixer(4, RENAME).update(new TaggedDynamic(new TypeReference("Settings"), settings("{}").value()),
                new DataVersion(1), new DataVersion(4), context);
        assertThat(context.getReport().fixExecutions()).isEmpty();
    }

    private static List<String> ran(AetherDataFixer fixer, int from, int to) {
        DiagnosticContext context = DiagnosticContext.create();
        fixer.update(settings("{}"), new DataVersion(from), new DataVersion(to), context);
        return context.getReport().fixExecutions().stream().map(FixExecution::fixName).toList();
    }

    private static List<String> warnings(AetherDataFixer fixer, TypeReference type, int from, int to) {
        DiagnosticContext context = DiagnosticContext.create();
        fixer.update(new TaggedDynamic(type, settings("{}").value()),
                new DataVersion(from), new DataVersion(to), context);
        return context.getReport().warnings();
    }

    private static Dynamic<JsonElement> rename(Dynamic<JsonElement> data) {
        Dynamic<JsonElement> theme = data.get("colorScheme");
        return theme == null ? data : data.remove("colorScheme").set("theme", theme);
    }

    private static Dynamic<JsonElement> group(Dynamic<JsonElement> data) {
        Dynamic<JsonElement> width = data.get("width");
        return width == null ? data : data.remove("width").set("window", data.emptyMap().set("width", width));
    }

    private static Step step(Step step, int from, int to) {
        return new Step(step.name(), from, to, step.change());
    }

    private static TaggedDynamic settings(String json) {
        return new TaggedDynamic(SETTINGS, new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
    }

    private static AetherDataFixer fixer(int current, Step... steps) {
        return new DataFixerRuntimeFactory().create(new DataVersion(current), new DataFixerBootstrap() {
            @Override
            public void registerSchemas(SchemaRegistry schemas) {
            }

            @Override
            public void registerFixes(FixRegistrar fixes) {
                for (Step step : steps) {
                    fixes.register(SETTINGS, step);
                }
            }
        });
    }

    private record Step(String name, int from, int to, UnaryOperator<Dynamic<JsonElement>> change)
            implements DataFix<JsonElement> {

        @Override
        public DataVersion fromVersion() {
            return new DataVersion(this.from);
        }

        @Override
        public DataVersion toVersion() {
            return new DataVersion(this.to);
        }

        @Override
        public Dynamic<JsonElement> apply(TypeReference type, Dynamic<JsonElement> input, DataFixerContext context) {
            return this.change.apply(input);
        }
    }
}
