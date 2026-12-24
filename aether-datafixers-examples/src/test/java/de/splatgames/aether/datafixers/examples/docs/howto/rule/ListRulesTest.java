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

package de.splatgames.aether.datafixers.examples.docs.howto.rule;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.rewrite.FieldAwareRule;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.Typed;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ListRulesTest {

    private static final GsonOps OPS = GsonOps.INSTANCE;

    // @start region="own-rule-test"
    @Test
    void keepsAnEntryThatHasBothNames() {
        TypeRewriteRule rule = ListRules.renameInEntries(
                GsonOps.INSTANCE, "accounts", "mail", "email");
        JsonElement old = JsonParser.parseString(
                "{\"accounts\":[{\"mail\":\"old\",\"email\":\"new\"}]}");

        assertThat(run(rule, old)).isEqualTo(old);
    }

    private static Object run(TypeRewriteRule rule, JsonElement json) {
        Dynamic<?> data = new Dynamic<>(GsonOps.INSTANCE, json);
        Typed<?> result = rule.applyOrThrow(new Typed<>(Type.PASSTHROUGH, data));
        return ((Dynamic<?>) result.value()).value();
    }
    // @end

    @Test
    void renamesInEveryListEntry() {
        assertThat(run(sequence(), json("howto/rule/mail-before.json")))
                .isEqualTo(json("howto/rule/mail-after.json"));
        assertThat(DocsFiles.text("howto/rule/mail-after.json")).contains("contacts");
    }

    @Test
    void keepsWhatDoesNotFit() {
        assertThat(run(sequence(), json("howto/rule/mail-unexpected.json")))
                .isEqualTo(json("howto/rule/mail-unexpected.json"));
        assertThat(run(sequence(), JsonParser.parseString("{}"))).isEqualTo(JsonParser.parseString("{}"));
        assertThat(run(sequence(), JsonParser.parseString("7"))).isEqualTo(JsonParser.parseString("7"));
    }

    // @start region="own-rule-condition-use"
    private static final TypeRewriteRule RENAME_AND_COUNT = Rules.seq(
            ListRules.requireList(OPS, "accounts"),
            ListRules.renameInEntries(OPS, "accounts", "mail", "email"),
            Rules.renameField(OPS, "count", "accountCount"));
    // @end

    @Test
    void aRuleWithoutAMatchStopsTheSequence() {
        JsonElement noList = JsonParser.parseString("{\"accounts\":\"none\",\"count\":0}");
        JsonElement list = JsonParser.parseString("{\"accounts\":[],\"count\":0}");
        Dynamic<?> data = new Dynamic<>(GsonOps.INSTANCE, noList);

        assertThat(RENAME_AND_COUNT.rewrite(Type.PASSTHROUGH, new Typed<>(Type.PASSTHROUGH, data)))
                .isEmpty();
        assertThat(run(Rules.tryOnce(RENAME_AND_COUNT), noList)).isEqualTo(noList);
        assertThat(run(RENAME_AND_COUNT, list))
                .isEqualTo(JsonParser.parseString("{\"accounts\":[],\"accountCount\":0}"));
    }

    @Test
    void theReportKnowsTheFieldOfABuiltInRule() {
        TypeRewriteRule rule = ListRules.renameInEntries(GsonOps.INSTANCE, "accounts", "a", "b");

        assertThat(rule).isInstanceOf(FieldAwareRule.class);
        assertThat(((FieldAwareRule) rule).fieldOperations().get(0).fieldPath())
                .containsExactly("accounts");
        assertThat(Rules.dynamicTransform("own", GsonOps.INSTANCE, data -> data))
                .isNotInstanceOf(FieldAwareRule.class);
    }

    private static TypeRewriteRule sequence() {
        return new RenameMailFields(new de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry())
                .makeRule(null, null);
    }

    private static JsonElement json(String file) {
        return JsonParser.parseString(DocsFiles.text(file));
    }
}
