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

package de.splatgames.aether.datafixers.examples.docs.howto.fields;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.DataFix;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.howto.AddLanguage;
import de.splatgames.aether.datafixers.examples.docs.howto.AddLineHeight;
import de.splatgames.aether.datafixers.examples.docs.howto.FontSizeToNumber;
import de.splatgames.aether.datafixers.examples.docs.howto.RemoveTelemetryId;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.UpdateEditorFields;
import de.splatgames.aether.datafixers.examples.docs.howto.ZoomToFactor;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class FieldSamplesTest {

    static Stream<Arguments> files() {
        return Stream.of(
                arguments("add-object-before.json", "add-object-after.json", fix(AddWindow::new)),
                arguments("swap-before.json", "swap-after.json", fix(SwapColors::new)),
                arguments("contrast-before.json", "contrast-after.json", fix(SplitContrast::new)),
                arguments("layout-before.json", "layout-after.json", fix(AddLayout::new)),
                arguments("boolean-before.json", "boolean-after.json", fix(AutoSaveToBoolean::new)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("files")
    void migratesTheDataShownOnThePage(String before, String after,
                                       Function<SchemaRegistry, DataFix<?>> fix) {
        assertThat(migrate(fix, DocsFiles.text("howto/fields/" + before)))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/fields/" + after)));
    }

    static Stream<Arguments> edges() {
        return Stream.of(
                // Add a field
                arguments("{'language':null}", "{'language':null}", fix(AddLanguage::new)),
                arguments("{'language':7}", "{'language':7}", fix(AddLanguage::new)),
                arguments("{'Language':'de'}", "{'Language':'de','language':'en'}", fix(AddLanguage::new)),
                arguments("{'window':{'width':900}}", "{'window':{'width':900}}", fix(AddWindow::new)),
                // Remove a field
                arguments("{'telemetryId':{'a':1},'x':2}", "{'x':2}", fix(RemoveTelemetryId::new)),
                arguments("{'telemetryId':null}", "{}", fix(RemoveTelemetryId::new)),
                arguments("{'ui':{'telemetryId':'a'}}", "{'ui':{'telemetryId':'a'}}", fix(RemoveTelemetryId::new)),
                // Change many fields
                arguments("{'font':'Fira Code'}", "{'fontFamily':'Fira Code','language':'en'}",
                        fix(UpdateEditorFields::new)),
                arguments("{}", "{'language':'en'}", fix(UpdateEditorFields::new)),
                // Change the type of a value
                arguments("{'fontSize':14}", "{'fontSize':14}", fix(FontSizeToNumber::new)),
                arguments("{'fontSize':'14.5'}", "{'fontSize':'14.5'}", fix(FontSizeToNumber::new)),
                arguments("{'fontSize':'1000'}", "{'fontSize':'1000'}", fix(FontSizeToNumber::new)),
                arguments("{'fontSize':'14 '}", "{'fontSize':'14 '}", fix(FontSizeToNumber::new)),
                arguments("{'fontSize':''}", "{'fontSize':''}", fix(FontSizeToNumber::new)),
                arguments("{'fontSize':null}", "{'fontSize':null}", fix(FontSizeToNumber::new)),
                arguments("{}", "{}", fix(FontSizeToNumber::new)),
                arguments("{'autoSave':'no'}", "{'autoSave':false}", fix(AutoSaveToBoolean::new)),
                arguments("{'autoSave':true}", "{'autoSave':true}", fix(AutoSaveToBoolean::new)),
                arguments("{'autoSave':'maybe'}", "{'autoSave':'maybe'}", fix(AutoSaveToBoolean::new)),
                // Transform a value
                arguments("{'zoom':'125'}", "{'zoom':'125'}", fix(ZoomToFactor::new)),
                arguments("{'zoom':null}", "{'zoom':null}", fix(ZoomToFactor::new)),
                arguments("{'theme':'dark'}", "{'theme':'dark'}", fix(ZoomToFactor::new)),
                arguments("{'theme':'dark'}", "{'theme':'dark'}", fix(SplitContrast::new)),
                arguments("{'theme':7}", "{'theme':7}", fix(SplitContrast::new)),
                arguments("{'theme':'high-contrast-dark-contrast'}",
                        "{'theme':'high-contrast-dark','highContrast':true}", fix(SplitContrast::new)),
                arguments("{'theme':'dark-contrast','highContrast':false}",
                        "{'theme':'dark','highContrast':true}", fix(SplitContrast::new)),
                arguments("{'fontSize':14}", "{'fontSize':14}", fix(SplitContrast::new)),
                // Compute a field from other fields
                arguments("{'fontSize':'large'}", "{'fontSize':'large'}", fix(AddLineHeight::new)),
                arguments("{'fontSize':14,'lineHeight':null}", "{'fontSize':14,'lineHeight':null}",
                        fix(AddLineHeight::new)),
                arguments("{'fontSize':15}", "{'fontSize':15,'lineHeight':22}", fix(AddLineHeight::new)),
                arguments("{'fontSize':14.7}", "{'fontSize':14.7,'lineHeight':21}", fix(AddLineHeight::new)),
                arguments("{'width':800,'height':800}", "{'width':800,'height':800,'layout':'tall'}",
                        fix(AddLayout::new)),
                arguments("{'width':1280}", "{'width':1280}", fix(AddLayout::new)),
                arguments("{'width':1280,'height':'full'}", "{'width':1280,'height':'full'}", fix(AddLayout::new)),
                // Change many fields: only one of the two colors
                arguments("{'textColor':'#fff'}", "{'backColor':'#fff'}", fix(SwapColors::new)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("edges")
    void handlesOtherDataAsThePagesSay(String before, String after, Function<SchemaRegistry, DataFix<?>> fix) {
        assertThat(migrate(fix, before)).isEqualTo(JsonParser.parseString(after));
    }

    @Test
    void theFixWithoutRulesRunsWithoutSchemas() {
        assertThat(update(plainFixer(), DocsFiles.text("howto/fields/merge-lists-before.json")))
                .isEqualTo(JsonParser.parseString(DocsFiles.text("howto/fields/merge-lists-after.json")));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{'recent':['a.txt'],'lines':[1,2]} | {'recent':[{'path':'a.txt','line':1}]}",
            "{'recent':['a.txt']}               | {'recent':[{'path':'a.txt'}]}",
            "{'recent':['a.txt'],'lines':7}     | {'recent':[{'path':'a.txt'}]}",
            "{'recent':[],'lines':[]}           | {'recent':[]}",
            "{'recent':'a.txt','lines':[1]}     | {'recent':'a.txt','lines':[1]}",
            "{'lines':[1]}                      | {'lines':[1]}"
    })
    void theFixWithoutRulesHandlesOtherLists(String before, String after) {
        assertThat(update(plainFixer(), before)).isEqualTo(JsonParser.parseString(after));
    }

    private static AetherDataFixer plainFixer() {
        return new DataFixerRuntimeFactory().create(PlainMigrations.CURRENT, new PlainMigrations());
    }

    @Test
    void changingADynamicReturnsACopy() {
        Dynamic<JsonElement> old = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{'a':1}"));
        old.set("b", old.createInt(2));
        old.remove("a");
        assertThat(old.value()).isEqualTo(JsonParser.parseString("{'a':1}"));
        assertThat(new RenameTheme<JsonElement>().name()).isEqualTo("rename-theme");
    }

    @Test
    void anObjectAddedToOneFileDoesNotReachTheNext() {
        AetherDataFixer fixer = DocsMigrations.fixer(AddWindow::new);
        JsonElement first = update(fixer, "{}");
        first.getAsJsonObject().getAsJsonObject("window").addProperty("width", 1);
        assertThat(update(fixer, "{}").getAsJsonObject().getAsJsonObject("window").get("width").getAsInt())
                .isEqualTo(1280);
    }

    private static JsonElement migrate(Function<SchemaRegistry, DataFix<?>> fix, String json) {
        return update(DocsMigrations.fixer(fix), json);
    }

    private static JsonElement update(AetherDataFixer fixer, String json) {
        return (JsonElement) fixer.update(settings(json), new DataVersion(1), new DataVersion(2)).value().value();
    }

    private static TaggedDynamic settings(String json) {
        return new TaggedDynamic(DocsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json)));
    }

    private static Function<SchemaRegistry, DataFix<?>> fix(Function<SchemaRegistry, DataFix<?>> constructor) {
        return constructor;
    }
}
