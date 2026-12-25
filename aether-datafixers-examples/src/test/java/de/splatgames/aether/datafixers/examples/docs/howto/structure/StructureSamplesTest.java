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

package de.splatgames.aether.datafixers.examples.docs.howto.structure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.examples.docs.howto.FlattenWindow;
import de.splatgames.aether.datafixers.examples.docs.howto.GroupWindowFields;
import de.splatgames.aether.datafixers.examples.docs.howto.LimitFontSize;
import de.splatgames.aether.datafixers.examples.docs.howto.MergeAuthorName;
import de.splatgames.aether.datafixers.examples.docs.howto.MoveFontSize;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameAccountMail;
import de.splatgames.aether.datafixers.examples.docs.howto.ReplaceClassicTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.SplitFont;
import de.splatgames.aether.datafixers.examples.docs.howto.UpdateWindow;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** Asserts the data files and the edge cases that the pages about structure state. */
class StructureSamplesTest {

    static Stream<Arguments> files() {
        return Stream.of(
                arguments("move-up", fix(MoveTitleUp::new)),
                arguments("move-unless-present", fix(MoveFontSizeUnlessPresent::new)),
                arguments("move-into-object", fix(AddSizeToWindow::new)),
                arguments("combine", fix(UpdateWindowSize::new)),
                arguments("list-to-objects", fix(RecentToObjects::new)),
                arguments("list-filter", fix(DropUntitled::new)),
                arguments("rename-kind", fix(RenamePanelKind::new)),
                arguments("theme-names", fix(RenameThemes::new)),
                arguments("only-with-window", fix(MaximizedOnlyWithWindow::new)),
                arguments("everywhere", fix(RenameWithEverywhere::new)));
    }

    static Stream<Arguments> otherData() {
        return Stream.of(
                arguments(fix(MoveFontSize::new),
                        "{\"fontSize\":14,\"editor\":{\"font\":{\"size\":9,\"family\":\"Fira\"}}}",
                        "{\"editor\":{\"font\":{\"size\":14,\"family\":\"Fira\"}}}"),
                arguments(fix(MoveFontSizeUnlessPresent::new),
                        "{\"fontSize\":14}",
                        "{\"editor\":{\"font\":{\"size\":14}}}"),
                arguments(fix(MoveFontSizeUnlessPresent::new),
                        "{\"fontSize\":14,\"editor\":{\"tabs\":4}}",
                        "{\"editor\":{\"tabs\":4,\"font\":{\"size\":14}}}"),
                arguments(fix(MoveFontSizeUnlessPresent::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(SplitFont::new),
                        "{\"font\":\"Fira 14\",\"fontSize\":12,\"fontFamily\":\"Mono\"}",
                        "{\"fontSize\":14,\"fontFamily\":\"Fira\"}"),
                arguments(fix(MergeAuthorName::new),
                        "{\"firstName\":\"Ada\",\"lastName\":\"Lovelace\",\"author\":\"Bob\"}",
                        "{\"author\":\"Ada Lovelace\"}"),
                arguments(fix(RenameAccountMail::new),
                        "{\"accounts\":[{\"mail\":\"new@example.com\",\"email\":\"old@example.com\"}]}",
                        "{\"accounts\":[{\"email\":\"new@example.com\"}]}"),
                arguments(fix(ChangePanelsByKind::new),
                        "{\"panels\":[{\"kind\":\"preview\",\"live\":false}]}",
                        "{\"panels\":[{\"kind\":\"preview\",\"live\":true}]}"),
                arguments(fix(ChangeOnePanel::new),
                        "{\"kind\":\"terminal\",\"shellVersion\":5}",
                        "{\"kind\":\"terminal\"}"),
                arguments(fix(ChangeOnePanel::new),
                        "{\"kind\":\"outline\",\"depth\":2}",
                        "{\"kind\":\"outline\",\"depth\":2}"),
                arguments(fix(RenameWithEverywhere::new),
                        "{\"preview\":{\"colorScheme\":\"light\"}}",
                        "{\"preview\":{\"colorScheme\":\"light\"}}"),
                arguments(fix(MoveFontSize::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(MoveFontSize::new),
                        "{\"fontSize\":null}",
                        "{\"editor\":{\"font\":{\"size\":null}}}"),
                arguments(fix(MoveFontSize::new),
                        "{\"fontSize\":14,\"editor\":{\"tabs\":4}}",
                        "{\"editor\":{\"tabs\":4,\"font\":{\"size\":14}}}"),
                arguments(fix(MoveFontSize::new),
                        "{\"fontSize\":14,\"editor\":\"vim\"}",
                        "{\"fontSize\":14,\"editor\":\"vim\"}"),
                arguments(fix(MoveFontSize::new),
                        "{\"fontSize\":14,\"editor\":null}",
                        "{\"editor\":{\"font\":{\"size\":14}}}"),
                arguments(fix(MoveFontSizeUnlessPresent::new),
                        "{\"fontSize\":14,\"editor\":\"vim\"}",
                        "{\"fontSize\":14,\"editor\":\"vim\"}"),
                arguments(fix(GroupWindowFields::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(UpdateWindow::new),
                        "{\"window\":\"max\"}",
                        "{\"window\":\"max\"}"),
                arguments(fix(UpdateWindow::new),
                        "{\"window\":null}",
                        "{\"window\":{\"maximized\":false}}"),
                arguments(fix(MoveTitleUp::new),
                        "{\"window\":{\"title\":\"Notes\"}}",
                        "{\"window\":{},\"title\":\"Notes\"}"),
                arguments(fix(MoveTitleUp::new),
                        "{\"window\":\"maximized\"}",
                        "{\"window\":\"maximized\"}"),
                arguments(fix(GroupWindowFields::new),
                        "{\"width\":\"wide\",\"height\":null}",
                        "{\"window\":{\"width\":\"wide\",\"height\":null}}"),
                arguments(fix(FlattenWindow::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(FlattenWindow::new),
                        "{\"theme\":\"dark\",\"window\":{}}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(FlattenWindow::new),
                        "{\"width\":640,\"window\":{\"width\":1280}}",
                        "{\"width\":1280}"),
                arguments(fix(FlattenWindow::new),
                        "{\"window\":{\"size\":{\"width\":1280}}}",
                        "{\"size\":{\"width\":1280}}"),
                arguments(fix(SplitFont::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(SplitFont::new),
                        "{\"font\":12}",
                        "{\"font\":12}"),
                arguments(fix(SplitFont::new),
                        "{\"font\":\"Fira Code\"}",
                        "{\"font\":\"Fira Code\"}"),
                arguments(fix(SplitFont::new),
                        "{\"fontFamily\":\"Fira Code\",\"fontSize\":14}",
                        "{\"fontFamily\":\"Fira Code\",\"fontSize\":14}"),
                arguments(fix(MergeAuthorName::new),
                        "{\"firstName\":\"Ada\",\"lastName\":null}",
                        "{\"firstName\":\"Ada\",\"lastName\":null}"),
                arguments(fix(MergeAuthorName::new),
                        "{\"author\":\"Ada Lovelace\"}",
                        "{\"author\":\"Ada Lovelace\"}"),
                arguments(fix(UpdateWindow::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\",\"window\":{\"maximized\":false}}"),
                arguments(fix(UpdateWindow::new),
                        "{\"window\":{\"title\":7}}",
                        "{\"window\":{\"title\":7,\"maximized\":false}}"),
                arguments(fix(UpdateWindow::new),
                        "{\"window\":{\"maximized\":true}}",
                        "{\"window\":{\"maximized\":true}}"),
                arguments(fix(MaximizedOnlyWithWindow::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(RenameAccountMail::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(RenameAccountMail::new),
                        "{\"accounts\":[]}",
                        "{\"accounts\":[]}"),
                arguments(fix(RenameAccountMail::new),
                        "{\"accounts\":[\"ada\",null,{\"mail\":\"a@example.com\"}]}",
                        "{\"accounts\":[\"ada\",null,{\"email\":\"a@example.com\"}]}"),
                arguments(fix(RenameAccountMail::new),
                        "{\"accounts\":{\"ada\":{\"mail\":\"a@example.com\"}}}",
                        "{\"accounts\":{\"ada\":{\"mail\":\"a@example.com\"}}}"),
                arguments(fix(RecentToObjects::new),
                        "{\"recent\":[{\"path\":\"notes.md\"},\"todo.md\",7]}",
                        "{\"recent\":[{\"path\":\"notes.md\"},{\"path\":\"todo.md\"},7]}"),
                arguments(fix(ChangePanelsByKind::new),
                        "{\"panels\":[{\"depth\":2},\"outline\",{\"kind\":3}]}",
                        "{\"panels\":[{\"depth\":2},\"outline\",{\"kind\":3}]}"),
                arguments(fix(ChangePanelsByKind::new),
                        "{\"panels\":[{\"kind\":\"Terminal\",\"shellVersion\":5}]}",
                        "{\"panels\":[{\"kind\":\"Terminal\",\"shellVersion\":5}]}"),
                arguments(fix(UpdateWindowSize::new),
                        "{\"theme\":\"dark\",\"w\":1280}",
                        "{\"theme\":\"dark\",\"window\":{\"width\":1280}}"),
                arguments(fix(ReplaceClassicTheme::new),
                        "{\"fontSize\":14}",
                        "{\"fontSize\":14}"),
                arguments(fix(ReplaceClassicTheme::new),
                        "{\"theme\":3}",
                        "{\"theme\":3}"),
                arguments(fix(ReplaceClassicTheme::new),
                        "{\"theme\":\"Classic\"}",
                        "{\"theme\":\"Classic\"}"),
                arguments(fix(LimitFontSize::new),
                        "{\"fontSize\":\"400\"}",
                        "{\"fontSize\":\"400\"}"),
                arguments(fix(LimitFontSize::new),
                        "{\"theme\":\"dark\"}",
                        "{\"theme\":\"dark\"}"),
                arguments(fix(RenameThemes::new),
                        "{\"theme\":\"light\"}",
                        "{\"theme\":\"bright\"}"),
                arguments(fix(RenameThemes::new),
                        "{\"theme\":\"solarized\"}",
                        "{\"theme\":\"solarized\"}"));
    }

    @ParameterizedTest
    @MethodSource("files")
    void changesTheDataAsShown(String name, Function<SchemaRegistry, DataFix<?>> fix) {
        assertThat(DocsMigrations.migrate(fix, DocsFiles.text("howto/structure/" + name + "-before.json")))
                .isEqualTo(DocsFiles.text("howto/structure/" + name + "-after.json"));
    }

    @Test
    void changesPanelsByTheirKind() {
        assertThat(DocsMigrations.migrate(ChangePanelsByKind::new, DocsFiles.text("howto/entries-by-kind-before.json")))
                .isEqualTo(DocsFiles.text("howto/entries-by-kind-after.json"));
    }

    @ParameterizedTest
    @MethodSource("otherData")
    void treatsOtherDataAsStated(Function<SchemaRegistry, DataFix<?>> fix, String before, String after) {
        assertThat(DocsMigrations.fixer(fix).update(
                new TaggedDynamic(DocsMigrations.SETTINGS, data(before)),
                new DataVersion(1),
                new DataVersion(2)).value().value())
                .isEqualTo(JsonParser.parseString(after));
    }

    @Test
    void aRuleSeesWhatTheRuleBeforeItReturned() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.seq(
                Rules.groupFields(ops, "window", "width", "h"),
                Rules.renameField(ops, "h", "height")), "{\"width\":1280,\"h\":800}"))
                .isEqualTo(JsonParser.parseString("{\"window\":{\"width\":1280,\"h\":800}}"));
    }

    @Test
    void groupingFirstWithTheNewNamesLeavesTheFieldsLoose() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.seq(
                Rules.groupFields(ops, "window", "width", "height"),
                Rules.renameField(ops, "w", "width"),
                Rules.renameField(ops, "h", "height")), "{\"w\":1280,\"h\":800}"))
                .extracting(result -> ((JsonObject) result).get("width").getAsInt(),
                        result -> ((JsonObject) result).get("height").getAsInt())
                .containsExactly(1280, 800);
    }

    @Test
    void theTraversalsReachOnlyTheTopLevel() {
        GsonOps ops = GsonOps.INSTANCE;
        TypeRewriteRule rename = Rules.renameField(ops, "colorScheme", "theme");
        for (TypeRewriteRule rule : List.of(Rules.everywhere(ops, rename),
                Rules.topDown(ops, rename), Rules.bottomUp(ops, rename))) {
            assertThat(apply(rule, "{\"colorScheme\":\"dark\",\"preview\":{\"colorScheme\":\"light\"}}"))
                    .isEqualTo(JsonParser.parseString(
                            "{\"theme\":\"dark\",\"preview\":{\"colorScheme\":\"light\"}}"));
        }
    }

    @Test
    void aSequenceOfFieldRulesMatchesDataWithoutTheFields() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.seq(
                Rules.renameField(ops, "w", "width"),
                Rules.removeField(ops, "telemetryId")), "{\"theme\":\"dark\"}"))
                .isEqualTo(JsonParser.parseString("{\"theme\":\"dark\"}"));
    }

    @Test
    void aMistypedNameIsAlwaysMissing() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.ifFieldMissing(ops, "teme", Rules.setField(ops, "theme", text("light"))),
                "{\"theme\":\"dark\"}")).isEqualTo(JsonParser.parseString("{\"theme\":\"light\"}"));
    }

    @Test
    void theOrderOfTwoConditionsDecides() {
        GsonOps ops = GsonOps.INSTANCE;
        TypeRewriteRule rule = Rules.seq(
                Rules.ifFieldEquals(ops, "theme", "light", Rules.setField(ops, "theme", text("bright"))),
                Rules.ifFieldEquals(ops, "theme", "classic", Rules.setField(ops, "theme", text("light"))));
        assertThat(apply(rule, "{\"theme\":\"classic\"}"))
                .isEqualTo(JsonParser.parseString("{\"theme\":\"light\"}"));
    }

    @Test
    void twoConditionsInARowRunOneAfterTheOther() {
        GsonOps ops = GsonOps.INSTANCE;
        TypeRewriteRule rule = Rules.seq(
                Rules.ifFieldEquals(ops, "theme", "classic", Rules.setField(ops, "theme", text("light"))),
                Rules.ifFieldEquals(ops, "theme", "light", Rules.setField(ops, "theme", text("bright"))));
        assertThat(apply(rule, "{\"theme\":\"classic\"}"))
                .isEqualTo(JsonParser.parseString("{\"theme\":\"bright\"}"));
    }

    @Test
    void anUnmetConditionDoesNotStopASequence() {
        GsonOps ops = GsonOps.INSTANCE;
        TypeRewriteRule rule = Rules.seq(
                Rules.ifFieldEquals(ops, "theme", "classic", Rules.setField(ops, "theme", text("light"))),
                Rules.removeField(ops, "telemetryId"));
        assertThat(apply(rule, "{\"theme\":\"dark\",\"telemetryId\":1}"))
                .isEqualTo(JsonParser.parseString("{\"theme\":\"dark\"}"));
    }

    @Test
    void aFieldWithTheValueNullExists() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.ifFieldExists(ops, "theme", Rules.setField(ops, "theme", text("light"))),
                "{\"theme\":null}")).isEqualTo(JsonParser.parseString("{\"theme\":\"light\"}"));
        assertThat(apply(Rules.ifFieldMissing(ops, "theme", Rules.setField(ops, "theme", text("light"))),
                "{\"theme\":null}")).isEqualTo(JsonParser.parseString("{\"theme\":null}"));
    }

    @Test
    void aNumberCanBeComparedWithADecimal() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.ifFieldEquals(ops, "fontSize", 5, Rules.removeField(ops, "fontSize")),
                "{\"fontSize\":5.0}")).isEqualTo(new JsonObject());
    }

    @Test
    void aPathReachesAListEntryByItsIndex() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.renameFieldAt(ops, "recent.0.file", "path"),
                "{\"recent\":[{\"file\":\"a.md\"},{\"file\":\"b.md\"}]}"))
                .isEqualTo(JsonParser.parseString("{\"recent\":[{\"path\":\"a.md\"},{\"file\":\"b.md\"}]}"));
    }

    @Test
    void aDotSeparatesFieldsOnlyInAPath() {
        GsonOps ops = GsonOps.INSTANCE;
        assertThat(apply(Rules.removeFieldAt(ops, "editor.fontSize"), "{\"editor.fontSize\":14}"))
                .isEqualTo(JsonParser.parseString("{\"editor.fontSize\":14}"));
        assertThat(apply(Rules.renameField(ops, "editor.fontSize", "fontSize"), "{\"editor.fontSize\":14}"))
                .isEqualTo(JsonParser.parseString("{\"fontSize\":14}"));
    }

    @Test
    void theOpsOfTheRuleDecideTheFormatOfTheResult() throws Exception {
        Dynamic<?> jackson = new Dynamic<>(JacksonJsonOps.INSTANCE,
                new ObjectMapper().readTree("{\"colorScheme\":\"dark\"}"));
        Dynamic<?> result = (Dynamic<?>) Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme")
                .apply(new Typed<>(Type.PASSTHROUGH, jackson)).value();
        assertThat(result.value()).isInstanceOf(JsonObject.class);
    }

    private static Dynamic<JsonElement> text(String value) {
        return new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive(value));
    }

    private static Dynamic<JsonElement> data(String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }

    private static Object apply(TypeRewriteRule rule, String json) {
        return ((Dynamic<?>) rule.apply(new Typed<>(Type.PASSTHROUGH, data(json))).value()).value();
    }

    private static Function<SchemaRegistry, DataFix<?>> fix(Function<SchemaRegistry, DataFix<?>> fix) {
        return fix;
    }
}
