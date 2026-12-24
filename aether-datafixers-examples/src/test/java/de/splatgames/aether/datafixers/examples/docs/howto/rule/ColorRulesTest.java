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
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ColorRulesTest {

    private static final GsonOps OPS = GsonOps.INSTANCE;

    // @start region="own-rule-test"
    @Test
    void addsTheHashToAColor() {
        assertThat(migrate("{'background':'1e1e1e'}"))
                .isEqualTo(json("{'background':'#1e1e1e'}"));
    }

    @Test
    void keepsTheNameOfAColor() {
        assertThat(migrate("{'background':'black'}"))
                .isEqualTo(json("{'background':'black'}"));
    }

    private static Object migrate(String old) {
        GsonOps ops = GsonOps.INSTANCE;
        TypeRewriteRule rule = ColorRules.addHash(ops, "background");
        Dynamic<?> data = new Dynamic<>(ops, json(old));
        Typed<?> result = rule.applyOrThrow(new Typed<>(Type.PASSTHROUGH, data));
        return ((Dynamic<?>) result.value()).value();
    }

    private static JsonElement json(String text) {
        return JsonParser.parseString(text);
    }
    // @end

    @Test
    void changesEveryColorOfTheFile() {
        TypeRewriteRule rule = new AddHashToColors(new SimpleSchemaRegistry()).makeRule(null, null);

        assertThat(run(rule, json(DocsFiles.text("howto/rule/colors-before.json"))))
                .isEqualTo(json(DocsFiles.text("howto/rule/colors-after.json")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "7", "null", "[]", "{'background':null}", "{'background':'#1e1e1e'}",
            "{'background':'fff'}", "{'background':303030}", "{'background':''}",
            "{'background':{'from':'1e1e1e','to':'000000'}}", "{'background':['1e1e1e']}"})
    void keepsWhatDoesNotFit(String old) {
        assertThat(migrate(old)).isEqualTo(json(old));
    }

    // @start region="own-rule-condition-use"
    private static final TypeRewriteRule MOVE_BACKGROUND = Rules.seq(
            ColorRules.requireText(OPS, "background"),
            ColorRules.addHash(OPS, "background"),
            Rules.renameField(OPS, "background", "backgroundColor"));
    // @end

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "7", "{'background':null}", "{'background':{'from':'1e1e1e','to':'000000'}}"})
    void aRuleWithoutAMatchStopsTheSequence(String old) {
        Typed<?> data = new Typed<>(Type.PASSTHROUGH, new Dynamic<>(OPS, json(old)));

        assertThat(MOVE_BACKGROUND.rewrite(Type.PASSTHROUGH, cast(data))).isEmpty();
        assertThat(run(Rules.tryOnce(MOVE_BACKGROUND), json(old))).isEqualTo(json(old));
    }

    @Test
    void theSequenceRunsIfTheConditionHolds() {
        assertThat(run(MOVE_BACKGROUND, json("{'background':'1e1e1e'}")))
                .isEqualTo(json("{'backgroundColor':'#1e1e1e'}"));
    }

    @Test
    void theReportKnowsTheFieldOfABuiltInRule() {
        TypeRewriteRule rule = ColorRules.addHash(OPS, "background");

        assertThat(rule).isInstanceOf(FieldAwareRule.class);
        assertThat(((FieldAwareRule) rule).fieldOperations().get(0).fieldPath())
                .containsExactly("background");
        assertThat(Rules.dynamicTransform("own", OPS, data -> data))
                .isNotInstanceOf(FieldAwareRule.class);
    }

    private static Object run(TypeRewriteRule rule, JsonElement json) {
        Typed<?> result = rule.applyOrThrow(
                new Typed<>(Type.PASSTHROUGH, new Dynamic<>(OPS, json)));
        return ((Dynamic<?>) result.value()).value();
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object value) {
        return (T) value;
    }
}
