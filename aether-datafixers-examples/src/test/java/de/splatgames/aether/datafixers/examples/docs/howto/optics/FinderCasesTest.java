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

package de.splatgames.aether.datafixers.examples.docs.howto.optics;

import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.optic.Finder;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;

import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/** What a finder does when the data does not have the expected shape. */
class FinderCasesTest {

    private static final Finder<?> WIDTH =
            Finder.field("window").then(Finder.field("width"));

    private static final Function<Dynamic<?>, Dynamic<?>> TO_800 = width -> width.createInt(800);

    @Test
    void updateChangesOnlyWhatExists() {
        assertThat(WIDTH.update(data("{'theme':'dark'}"), TO_800)).isEqualTo(data("{'theme':'dark'}"));
        assertThat(WIDTH.update(data("{'window':{}}"), TO_800)).isEqualTo(data("{'window':{}}"));
        assertThat(WIDTH.update(data("{'window':'big'}"), TO_800)).isEqualTo(data("{'window':'big'}"));
        assertThat(WIDTH.update(data("{'window':{'width':null}}"), TO_800))
                .isEqualTo(data("{'window':{'width':800}}"));
        assertThat(WIDTH.update(data("{'window':{'width':'wide'}}"), width -> width))
                .isEqualTo(data("{'window':{'width':'wide'}}"));
    }

    @Test
    void setAddsTheLastFieldButNoParents() {
        Dynamic<?> width = data("800");

        assertThat(WIDTH.set(data("{'window':{}}"), width)).isEqualTo(data("{'window':{'width':800}}"));
        assertThat(WIDTH.set(data("{'theme':'dark'}"), width)).isEqualTo(data("{'theme':'dark'}"));
    }

    @Test
    void indexesCountFromZeroAndNeverGrowTheList() {
        Finder<?> second = Finder.field("recent").then(Finder.index(1));

        assertThat(second.get(data("{'recent':['a','b']}"))).isEqualTo(data("'b'"));
        assertThat(second.get(data("{'recent':['a']}"))).isNull();
        assertThat(second.set(data("{'recent':['a']}"), data("'x'"))).isEqualTo(data("{'recent':['a']}"));
        assertThat(second.set(data("{'recent':'a'}"), data("'x'"))).isEqualTo(data("{'recent':'a'}"));
    }

    @Test
    void remainderIsEverythingExceptTheNamedFields() {
        Finder<?> rest = Finder.remainder("version");
        Dynamic<?> settings = data("{'version':3,'theme':'dark'}");

        assertThat(rest.get(settings)).isEqualTo(data("{'theme':'dark'}"));
        assertThat(rest.set(settings, data("{'zoom':2}"))).isEqualTo(data("{'version':3,'zoom':2}"));
        assertThat(rest.get(data("[1]"))).isNull();
        assertThat(Finder.identity().get(settings)).isEqualTo(settings);
    }

    @Test
    void aFinderReachesNamesThatContainADot() {
        Finder<?> tab = Finder.field("editor.tabSize");

        assertThat(tab.update(data("{'editor.tabSize':8}"), size -> size.createInt(4)))
                .isEqualTo(data("{'editor.tabSize':4}"));
    }

    @Test
    void thePathRuleDoesTheSameForOnePlace() {
        Dynamic<?> settings = data("{'window':{'width':640}}");

        assertThat(Rules.transformFieldAt(GsonOps.INSTANCE, "window.width", TO_800)
                .applyOrThrow(new Typed<>(Type.PASSTHROUGH, settings)).value())
                .isEqualTo(WIDTH.update(settings, TO_800));
    }

    @Test
    void changesTheFirstEntryOfAList() {
        assertThat(FirstRecentFile.archive(data(DocsFiles.text("howto/optics/first-file-before.json"))))
                .isEqualTo(data(DocsFiles.text("howto/optics/first-file-after.json")));
        assertThat(FirstRecentFile.archive(data("{'recent':[]}"))).isEqualTo(data("{'recent':[]}"));
        assertThat(FirstRecentFile.archive(data("{'recent':[{'path':7}]}")))
                .isEqualTo(data("{'recent':[{'path':7}]}"));
        assertThat(FirstRecentFile.hasRecentFile(data("{'recent':[{'path':'a'}]}"))).isTrue();
        assertThat(FirstRecentFile.hasRecentFile(data("{'recent':[]}"))).isFalse();
    }

    private static Dynamic<?> data(String json) {
        return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
    }
}
