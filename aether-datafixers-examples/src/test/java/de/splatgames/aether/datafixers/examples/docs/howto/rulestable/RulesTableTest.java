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

package de.splatgames.aether.datafixers.examples.docs.howto.rulestable;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.diagnostic.DiagnosticContext;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.Fixes;
import de.splatgames.aether.datafixers.api.optic.Finder;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.Type;
import de.splatgames.aether.datafixers.api.type.TypeRegistry;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.core.type.SimpleTypeRegistry;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import de.splatgames.aether.datafixers.testkit.harness.DataFixTester;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** Runs every row of the reference page "Rules at a glance" inside a real fix. */
class RulesTableTest {

    private static final GsonOps OPS = GsonOps.INSTANCE;

    /** Marks what a function of the reader received. */
    private static final Function<Dynamic<?>, Dynamic<?>> MARK = value -> value.createString("changed");
    private static final Function<Dynamic<JsonElement>, Dynamic<JsonElement>> SET_X =
            data -> data.set("x", data.createInt(1));

    static Stream<Arguments> fieldRules() {
        TypeRewriteRule rename = Rules.renameField(OPS, "a", "b");
        TypeRewriteRule renameMany = Rules.renameFields(OPS, renames("a", "b", "b", "c"));
        TypeRewriteRule add = Rules.addField(OPS, "a", number(9));
        TypeRewriteRule set = Rules.setField(OPS, "a", number(9));
        TypeRewriteRule transform = Rules.transformField(OPS, "a", MARK);
        TypeRewriteRule group = Rules.groupFields(OPS, "g", "a", "b");
        TypeRewriteRule flatten = Rules.flattenField(OPS, "g");
        TypeRewriteRule move = Rules.moveField(OPS, "a", "g.a");
        TypeRewriteRule copy = Rules.copyField(OPS, "a", "g.a");
        TypeRewriteRule free = Rules.dynamicTransform("mark", OPS, data -> SET_X.apply(gson(data)));
        return Stream.of(
                arguments("renameField", rename, "{\"a\":1,\"z\":2}", "{\"z\":2,\"b\":1}"),
                arguments("renameField missing", rename, "{\"z\":2}", "{\"z\":2}"),
                arguments("renameField null", rename, "{\"a\":null}", "{\"b\":null}"),
                arguments("renameField any type", rename, "{\"a\":[1]}", "{\"b\":[1]}"),
                arguments("renameField existing", rename, "{\"a\":1,\"b\":2}", "{\"b\":1}"),
                arguments("renameFields existing", renameMany, "{\"b\":1,\"c\":2}", "{\"c\":1}"),
                arguments("addField no object", add, "[1]", "[1]"),
                arguments("setField no object", set, "7", "7"),
                arguments("renameFields in order", renameMany, "{\"a\":1}", "{\"c\":1}"),
                arguments("renameFields partly missing", renameMany, "{\"b\":1}", "{\"c\":1}"),
                arguments("removeField", Rules.removeField(OPS, "a"), "{\"a\":[1],\"z\":2}", "{\"z\":2}"),
                arguments("removeField missing", Rules.removeField(OPS, "a"), "{\"z\":2}", "{\"z\":2}"),
                arguments("removeFields", Rules.removeFields(OPS, "a", "b"), "{\"a\":1,\"z\":2}", "{\"z\":2}"),
                arguments("addField", add, "{}", "{\"a\":9}"),
                arguments("addField existing", add, "{\"a\":\"x\"}", "{\"a\":\"x\"}"),
                arguments("addField null", add, "{\"a\":null}", "{\"a\":null}"),
                arguments("setField", set, "{}", "{\"a\":9}"),
                arguments("setField existing", set, "{\"a\":\"x\"}", "{\"a\":9}"),
                arguments("transformField", transform, "{\"a\":1}", "{\"a\":\"changed\"}"),
                arguments("transformField any type", transform, "{\"a\":[1]}", "{\"a\":\"changed\"}"),
                arguments("transformField null", transform, "{\"a\":null}", "{\"a\":\"changed\"}"),
                arguments("transformField missing", transform, "{\"z\":2}", "{\"z\":2}"),
                arguments("groupFields", group, "{\"a\":1,\"b\":2,\"z\":3}", "{\"z\":3,\"g\":{\"a\":1,\"b\":2}}"),
                arguments("groupFields partly missing", group, "{\"a\":1}", "{\"g\":{\"a\":1}}"),
                arguments("groupFields all missing", group, "{\"z\":3}", "{\"z\":3}"),
                arguments("groupFields all missing existing", group, "{\"g\":{\"x\":1}}", "{\"g\":{\"x\":1}}"),
                arguments("groupFields existing", group, "{\"a\":1,\"g\":{\"x\":1}}", "{\"g\":{\"a\":1}}"),
                arguments("groupFields no object", group, "[1]", "[1]"),
                arguments("flattenField", flatten, "{\"g\":{\"a\":1}}", "{\"a\":1}"),
                arguments("flattenField missing", flatten, "{\"a\":1}", "{\"a\":1}"),
                arguments("flattenField existing", flatten, "{\"a\":0,\"g\":{\"a\":1}}", "{\"a\":1}"),
                arguments("flattenField no object", flatten, "{\"g\":[1]}", "{\"g\":[1]}"),
                arguments("moveField", move, "{\"a\":1}", "{\"g\":{\"a\":1}}"),
                arguments("moveField missing", move, "{\"z\":2}", "{\"z\":2}"),
                arguments("moveField existing", move, "{\"a\":1,\"g\":{\"a\":0}}", "{\"g\":{\"a\":1}}"),
                arguments("moveField other parent", move, "{\"a\":1,\"g\":[1]}", "{\"a\":1,\"g\":[1]}"),
                arguments("moveField null parent", move, "{\"a\":1,\"g\":null}", "{\"g\":{\"a\":1}}"),
                arguments("copyField other parent", copy, "{\"a\":1,\"g\":7}", "{\"a\":1,\"g\":7}"),
                arguments("copyField", copy, "{\"a\":1}", "{\"a\":1,\"g\":{\"a\":1}}"),
                arguments("copyField missing", copy, "{\"z\":2}", "{\"z\":2}"),
                arguments("copyField existing", copy, "{\"a\":1,\"g\":{\"a\":0}}", "{\"a\":1,\"g\":{\"a\":1}}"),
                arguments("dynamicTransform", free, "{}", "{\"x\":1}"));
    }

    static Stream<Arguments> pathRules() {
        TypeRewriteRule transform = Rules.transformFieldAt(OPS, "w.a", MARK);
        TypeRewriteRule rename = Rules.renameFieldAt(OPS, "w.a", "b");
        TypeRewriteRule remove = Rules.removeFieldAt(OPS, "w.a");
        TypeRewriteRule add = Rules.addFieldAt(OPS, "w.a", number(9));
        TypeRewriteRule update = Rules.updateAt("update", OPS,
                Finder.field("w").then(Finder.field("a")), MARK);
        return Stream.of(
                arguments("transformFieldAt", transform, "{\"w\":{\"a\":1}}", "{\"w\":{\"a\":\"changed\"}}"),
                arguments("transformFieldAt no parent", transform, "{}", "{}"),
                arguments("transformFieldAt other parent", transform, "{\"w\":7}", "{\"w\":7}"),
                arguments("transformFieldAt list index", Rules.transformFieldAt(OPS, "l.1.a", MARK),
                        "{\"l\":[{\"a\":1},{\"a\":2}]}", "{\"l\":[{\"a\":1},{\"a\":\"changed\"}]}"),
                arguments("transformFieldAt past the list", Rules.transformFieldAt(OPS, "l.5.a", MARK),
                        "{\"l\":[{\"a\":1}]}", "{\"l\":[{\"a\":1}]}"),
                arguments("renameFieldAt", rename, "{\"w\":{\"a\":1}}", "{\"w\":{\"b\":1}}"),
                arguments("renameFieldAt no parent", rename, "{}", "{}"),
                arguments("renameFieldAt other parent", rename, "{\"w\":7}", "{\"w\":7}"),
                arguments("removeFieldAt", remove, "{\"w\":{\"a\":1}}", "{\"w\":{}}"),
                arguments("removeFieldAt no parent", remove, "{}", "{}"),
                arguments("removeFieldAt other parent", remove, "{\"w\":7}", "{\"w\":7}"),
                arguments("addFieldAt", add, "{\"w\":{}}", "{\"w\":{\"a\":9}}"),
                arguments("addFieldAt no parent", add, "{}", "{\"w\":{\"a\":9}}"),
                arguments("addFieldAt other parent", add, "{\"w\":7}", "{\"w\":7}"),
                arguments("addFieldAt list as parent", add, "{\"w\":[1]}", "{\"w\":[1]}"),
                arguments("addFieldAt null parent", add, "{\"w\":null}", "{\"w\":{\"a\":9}}"),
                arguments("addFieldAt list index", Rules.addFieldAt(OPS, "l.0.a", number(9)),
                        "{\"l\":[{},{}]}", "{\"l\":[{\"a\":9},{}]}"),
                arguments("addFieldAt digits in an object", Rules.addFieldAt(OPS, "l.0.a", number(9)),
                        "{\"l\":{\"0\":{}}}", "{\"l\":{\"0\":{\"a\":9}}}"),
                arguments("addFieldAt past the list", Rules.addFieldAt(OPS, "l.0.a", number(9)),
                        "{\"l\":[]}", "{\"l\":[]}"),
                arguments("removeFieldAt list index", Rules.removeFieldAt(OPS, "l.0"),
                        "{\"l\":[1,2]}", "{\"l\":[2]}"),
                arguments("moveField inside one list", Rules.moveField(OPS, "recent.0", "recent.1"),
                        "{\"recent\":[1,2,3]}", "{\"recent\":[2,1,3]}"),
                arguments("moveField to the front of its list", Rules.moveField(OPS, "recent.2", "recent.0"),
                        "{\"recent\":[1,2,3]}", "{\"recent\":[3,1,2]}"),
                arguments("moveField to the last index", Rules.moveField(OPS, "recent.0", "recent.2"),
                        "{\"recent\":[1,2,3]}", "{\"recent\":[2,3,1]}"),
                arguments("moveField past the list", Rules.moveField(OPS, "recent.0", "recent.3"),
                        "{\"recent\":[1,2,3]}", "{\"recent\":[1,2,3]}"),
                arguments("moveField into a later entry", Rules.moveField(OPS, "recent.0", "recent.1.file"),
                        "{\"recent\":[1,{},{}]}", "{\"recent\":[{},{\"file\":1}]}"),
                arguments("renameFieldAt existing", rename, "{\"w\":{\"a\":1,\"b\":2}}", "{\"w\":{\"b\":1}}"),
                arguments("addFieldAt existing", add, "{\"w\":{\"a\":1}}", "{\"w\":{\"a\":1}}"),
                arguments("updateAt", update, "{\"w\":{\"a\":1}}", "{\"w\":{\"a\":\"changed\"}}"),
                arguments("updateAt missing", update, "{\"w\":{}}", "{\"w\":{}}"));
    }

    static Stream<Arguments> batchOperations() {
        TypeRewriteRule add = Rules.batch(OPS, batch -> batch.addIfMissing("a", data -> data.get("b")));
        TypeRewriteRule addStatic = Rules.batch(OPS, batch -> batch.addIfMissingStatic("a", number(9)));
        TypeRewriteRule transform = Rules.batch(OPS,
                batch -> batch.transform("a", value -> value.createInt(9)));
        return Stream.of(
                arguments("rename then set", Rules.batch(OPS, batch -> batch.rename("a", "b")
                        .set("c", data -> data.get("b"))), "{\"a\":1}", "{\"b\":1,\"c\":1}"),
                arguments("rename missing", Rules.batch(OPS, batch -> batch.rename("a", "b")), "{}", "{}"),
                arguments("rename existing", Rules.batch(OPS, batch -> batch.rename("a", "b")),
                        "{\"a\":1,\"b\":2}", "{\"b\":1}"),
                arguments("batch no object", addStatic, "[1]", "[1]"),
                arguments("remove", Rules.batch(OPS, batch -> batch.remove("a")), "{\"a\":1}", "{}"),
                arguments("remove missing", Rules.batch(OPS, batch -> batch.remove("a")), "{}", "{}"),
                arguments("set existing", Rules.batch(OPS, batch -> batch.set("a", data -> data.get("b"))),
                        "{\"a\":1,\"b\":2}", "{\"a\":2,\"b\":2}"),
                arguments("setStatic existing", Rules.batch(OPS, batch -> batch.setStatic("a", number(9))),
                        "{\"a\":1}", "{\"a\":9}"),
                arguments("transform", transform, "{\"a\":[1]}", "{\"a\":9}"),
                arguments("transform missing", transform, "{}", "{}"),
                arguments("addIfMissing", add, "{\"b\":2}", "{\"b\":2,\"a\":2}"),
                arguments("addIfMissing existing", add, "{\"a\":null,\"b\":2}", "{\"a\":null,\"b\":2}"),
                arguments("addIfMissingStatic", addStatic, "{}", "{\"a\":9}"),
                arguments("addIfMissingStatic existing", addStatic, "{\"a\":1}", "{\"a\":1}"));
    }

    static Stream<Arguments> conditions() {
        TypeRewriteRule inner = Rules.setField(OPS, "x", number(1));
        List<Arguments> rows = new ArrayList<>();
        Map<String, TypeRewriteRule> exists = Map.of(
                "rule", Rules.ifFieldExists(OPS, "a", inner), "function", Rules.ifFieldExists(OPS, "a", SET_X));
        Map<String, TypeRewriteRule> missing = Map.of(
                "rule", Rules.ifFieldMissing(OPS, "a", inner), "function", Rules.ifFieldMissing(OPS, "a", SET_X));
        Map<String, TypeRewriteRule> equal = Map.of(
                "rule", Rules.ifFieldEquals(OPS, "a", "v", inner),
                "function", Rules.ifFieldEquals(OPS, "a", "v", SET_X));
        for (String kind : List.of("rule", "function")) {
            rows.add(arguments("exists " + kind, exists.get(kind), "{\"a\":null}", "{\"a\":null,\"x\":1}"));
            rows.add(arguments("exists no " + kind, exists.get(kind), "{}", "{}"));
            rows.add(arguments("missing " + kind, missing.get(kind), "{}", "{\"x\":1}"));
            rows.add(arguments("missing no " + kind, missing.get(kind), "{\"a\":null}", "{\"a\":null}"));
            rows.add(arguments("equals " + kind, equal.get(kind), "{\"a\":\"v\"}", "{\"a\":\"v\",\"x\":1}"));
            rows.add(arguments("equals other " + kind, equal.get(kind), "{\"a\":\"w\"}", "{\"a\":\"w\"}"));
            rows.add(arguments("equals type " + kind, equal.get(kind), "{\"a\":7}", "{\"a\":7}"));
            rows.add(arguments("equals absent " + kind, equal.get(kind), "{}", "{}"));
        }
        TypeRewriteRule five = Rules.ifFieldEquals(OPS, "a", 5, inner);
        rows.add(arguments("equals number", five, "{\"a\":5.0}", "{\"a\":5.0,\"x\":1}"));
        rows.add(arguments("equals other number", five, "{\"a\":5.7}", "{\"a\":5.7}"));
        rows.add(arguments("equals text of the number", five, "{\"a\":\"5\"}", "{\"a\":\"5\"}"));
        TypeRewriteRule own = Rules.conditionalTransform(OPS, data -> data.has("a"), SET_X);
        rows.add(arguments("conditionalTransform", own, "{\"a\":1}", "{\"a\":1,\"x\":1}"));
        rows.add(arguments("conditionalTransform no", own, "{}", "{}"));
        return rows.stream();
    }

    static Stream<Arguments> combinations() {
        TypeRewriteRule first = Rules.setField(OPS, "a", number(1));
        TypeRewriteRule last = Rules.setField(OPS, "b", number(2));
        TypeRewriteRule never = TypeRewriteRule.fail();
        TypeRewriteRule renameMissing = Rules.renameField(OPS, "none", "other");
        return Stream.of(
                arguments("seq", Rules.seq(first, last), "{}", "{\"a\":1,\"b\":2}"),
                arguments("seq no match", Rules.seq(first, never, last), "{}", "{}"),
                arguments("seq missing field", Rules.seq(first, renameMissing, last), "{}", "{\"a\":1,\"b\":2}"),
                arguments("seqAll no match", Rules.seqAll(first, never, last), "{}", "{\"a\":1,\"b\":2}"),
                arguments("tryOnce in seq", Rules.seq(first, Rules.tryOnce(never), last), "{}", "{\"a\":1,\"b\":2}"),
                arguments("checkOnce in seq", Rules.seq(first, Rules.checkOnce(never), last), "{}", "{}"),
                arguments("choice", Rules.choice(never, first, last), "{}", "{\"a\":1}"),
                arguments("choice after a missing field", Rules.choice(renameMissing, first), "{}", "{}"),
                arguments("choice no match in seq", Rules.seq(first, Rules.choice(never)), "{}", "{}"),
                arguments("noop", Rules.noop(), "{\"a\":7}", "{\"a\":7}"),
                arguments("composite", Fixes.composite("all", first, never, last), "{}", "{\"a\":1,\"b\":2}"),
                arguments("conditional false", Rules.seq(first,
                        Fixes.conditional("no", typed -> false, last)), "{}", "{}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource({"fieldRules", "pathRules", "batchOperations", "conditions", "combinations"})
    void behavesAsTheTableSays(String row, TypeRewriteRule rule, String before, String after) {
        assertThat(run(in -> rule, before)).isEqualTo(JsonParser.parseString(after).toString());
    }

    @Test
    void aReplacedValueAndAWrongShapeGiveAWarning() {
        String both = "{\"a\":1,\"b\":2,\"g\":{\"a\":0}}";
        for (TypeRewriteRule rule : List.of(Rules.renameField(OPS, "a", "b"),
                Rules.renameFields(OPS, renames("a", "b")), Rules.groupFields(OPS, "g", "a"),
                Rules.flattenField(OPS, "g"), Rules.moveField(OPS, "a", "g.a"), Rules.copyField(OPS, "a", "g.a"),
                Rules.batch(OPS, batch -> batch.rename("a", "b")))) {
            assertThat(warnings(rule, both)).singleElement().asString()
                    .endsWith("already had another value, which was replaced and is lost");
        }
        assertThat(warnings(Rules.renameFieldAt(OPS, "w.a", "b"), "{\"w\":{\"a\":1,\"b\":2}}")).hasSize(1);
        assertThat(warnings(Rules.renameField(OPS, "a", "b"), "{\"a\":1,\"b\":null}")).isEmpty();
        assertThat(warnings(Rules.renameField(OPS, "a", "b"), "{\"a\":1,\"b\":1}")).isEmpty();
        assertThat(warnings(Rules.setField(OPS, "a", number(9)), both)).isEmpty();
        assertThat(warnings(Rules.batch(OPS, batch -> batch.setStatic("a", number(9))), both)).isEmpty();
        assertThat(warnings(Rules.addFieldAt(OPS, "w.a", number(9)), "{\"w\":7}")).containsExactly(
                "addFieldAt(w.a): nothing was changed, because 'w' is a number and not an object");
        assertThat(warnings(TypeRewriteRule.fail(), "{}")).singleElement().asString()
                .contains("its rule did not match");
    }

    @Test
    void anEmptyNameInAPathIsRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> Rules.removeFieldAt(OPS, "window..title"));
    }

    @Test
    void aRuleForAnotherTypeDoesNotMatch() {
        TypeRewriteRule change = Rules.setField(OPS, "b", number(2));
        TypeRewriteRule first = Rules.setField(OPS, "a", number(1));
        assertThat(run(in -> change.ifType(in.require(DocsMigrations.SETTINGS)))).isEqualTo("{\"b\":2}");
        assertThat(run(in -> change.ifType(in.require(DocsMigrations.PROFILE)))).isEqualTo("{}");
        assertThat(run(in -> Rules.seq(first,
                Rules.ifType(in.require(DocsMigrations.PROFILE), change)))).isEqualTo("{}");
        assertThat(run(in -> Rules.seqAll(first,
                Rules.ifType(in.require(DocsMigrations.PROFILE), change)))).isEqualTo("{\"a\":1}");
        assertThat(run(in -> Rules.seq(first,
                Fixes.renameField(OPS, "a", "c", in.require(DocsMigrations.PROFILE))))).isEqualTo("{}");
        assertThat(run(in -> Rules.seq(first,
                Fixes.renameField(OPS, "a", "c", in.require(DocsMigrations.SETTINGS))))).isEqualTo("{\"c\":1}");
    }

    @Test
    void fixesForATagFieldChangeOnlyThatTag() {
        Function<Schema, TypeRewriteRule> choice = in -> Fixes.fixChoice(OPS, "kind",
                in.require(DocsMigrations.SETTINGS), Map.of("k", data -> SET_X.apply(gson(data))));
        assertThat(run(choice, "{\"kind\":\"k\"}")).isEqualTo("{\"kind\":\"k\",\"x\":1}");
        assertThat(run(choice, "{\"kind\":\"other\"}")).isEqualTo("{\"kind\":\"other\"}");
        Function<Schema, TypeRewriteRule> rename = in -> Fixes.renameChoice(OPS, "kind", "k", "n",
                in.require(DocsMigrations.SETTINGS));
        assertThat(run(rename, "{\"kind\":\"k\"}")).isEqualTo("{\"kind\":\"n\"}");
        assertThat(run(rename, "{\"kind\":\"other\"}")).isEqualTo("{\"kind\":\"other\"}");
        assertThat(run(rename, "{}")).isEqualTo("{}");
        TypeRewriteRule first = Rules.setField(OPS, "a", number(1));
        for (Function<Schema, TypeRewriteRule> rule : List.of(choice, rename)) {
            assertThat(run(in -> Rules.seq(first, rule.apply(in)), "{}")).isEqualTo("{\"a\":1}");
            assertThat(run(in -> Rules.seq(first, rule.apply(in)), "{\"kind\":7}")).isEqualTo("{\"kind\":7}");
        }
    }

    @Test
    void theOtherRulesForOneType() {
        Function<Schema, TypeRewriteRule> free = in -> Fixes.fixTypeEverywhere("free", OPS,
                in.require(DocsMigrations.SETTINGS), data -> SET_X.apply(gson(data)));
        assertThat(run(free)).isEqualTo("{\"x\":1}");
        assertThat(run(in -> Rules.transformType("set", dataType(in, DocsMigrations.SETTINGS), SET_X)))
                .isEqualTo("{\"x\":1}");
        assertThat(run(in -> Rules.transformType("set", dataType(in, DocsMigrations.PROFILE), SET_X)))
                .isEqualTo("{}");
        Function<Schema, TypeRewriteRule> add = in -> Fixes.addField(OPS, "a", Type.INT, () -> 9,
                in.require(DocsMigrations.SETTINGS));
        assertThat(run(add)).isEqualTo("{\"a\":9}");
        assertThat(run(add, "{\"a\":1}")).isEqualTo("{\"a\":1}");
        assertThat(run(in -> Fixes.removeField(OPS, "a", in.require(DocsMigrations.SETTINGS)),
                "{\"a\":1}")).isEqualTo("{}");
        assertThat(run(in -> Fixes.transformField(OPS, "a", MARK, in.require(DocsMigrations.SETTINGS)),
                "{\"a\":1}")).isEqualTo("{\"a\":\"changed\"}");
    }

    @Test
    void traversalsInsideAFixReachOnlyTheRoot() {
        TypeRewriteRule rename = Rules.renameField(OPS, "a", "b");
        String nested = "{\"a\":1,\"c\":{\"a\":2}}";
        String changed = "{\"c\":{\"a\":2},\"b\":1}";
        TypeTemplate inner = DSL.field("c", DSL.remainder());
        for (TypeTemplate declared : List.of(DSL.remainder(), inner, DSL.and(inner, DSL.remainder()),
                DSL.and(DSL.field("a", DSL.string()), DSL.field("c", DSL.field("a", DSL.intType()))))) {
            assertThat(runDeclared(declared, Rules.everywhere(OPS, rename), nested)).isEqualTo(changed);
            assertThat(runDeclared(declared, Rules.topDown(OPS, rename), nested)).isEqualTo(changed);
            assertThat(runDeclared(declared, Rules.bottomUp(OPS, rename), nested)).isEqualTo(changed);
            assertThat(runDeclared(declared, Rules.all(OPS, rename), nested)).isEqualTo(nested);
            assertThat(runDeclared(declared, Rules.one(OPS, rename), nested)).isEqualTo(nested);
        }
        TypeRewriteRule first = Rules.setField(OPS, "z", number(1));
        assertThat(run(in -> Rules.seq(first, Rules.all(OPS, rename)))).isEqualTo("{\"z\":1}");
        assertThat(run(in -> Rules.seq(first, Rules.one(OPS, rename)))).isEqualTo("{}");
    }

    @Test
    void logPrintsAndRunsTheRule() {
        List<String> lines = new ArrayList<>();
        assertThat(run(in -> Rules.log("adding x", Rules.setField(OPS, "x", number(1)), lines::add)))
                .isEqualTo("{\"x\":1}");
        assertThat(lines).singleElement().asString().startsWith("[Rule] adding x on type: ");
    }

    private static List<String> warnings(TypeRewriteRule rule, String json) {
        DiagnosticContext context = DiagnosticContext.create();
        DocsMigrations.fixer(schemas -> new OneRule(schemas, in -> rule)).update(
                new TaggedDynamic(DocsMigrations.SETTINGS, new Dynamic<>(OPS, JsonParser.parseString(json))),
                new DataVersion(1), new DataVersion(2), context);
        return context.getReport().warnings();
    }

    private static String runDeclared(TypeTemplate declared, TypeRewriteRule rule, String json) {
        SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        schemas.register(new DeclaredSchema(1, declared));
        schemas.register(new DeclaredSchema(2, declared));
        return DataFixTester.forFix(new OneRule(schemas, in -> rule))
                .withInput(new Dynamic<Object>(untyped(), JsonParser.parseString(json)))
                .forType(DocsMigrations.SETTINGS.getId()).apply().value().toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static DynamicOps<Object> untyped() {
        return (DynamicOps) OPS;
    }

    private static String run(Function<Schema, TypeRewriteRule> rule) {
        return run(rule, "{}");
    }

    private static String run(Function<Schema, TypeRewriteRule> rule, String json) {
        TaggedDynamic old = new TaggedDynamic(DocsMigrations.SETTINGS,
                new Dynamic<>(OPS, JsonParser.parseString(json)));
        return DocsMigrations.fixer(schemas -> new OneRule(schemas, rule))
                .update(old, new DataVersion(1), new DataVersion(2)).value().value().toString();
    }

    private static Map<String, String> renames(String... names) {
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 0; i < names.length; i += 2) {
            result.put(names[i], names[i + 1]);
        }
        return result;
    }

    private static Dynamic<JsonElement> number(int value) {
        return new Dynamic<>(OPS, OPS.createInt(value));
    }

    @SuppressWarnings("unchecked")
    private static Type<Dynamic<JsonElement>> dataType(Schema schema, TypeReference type) {
        return (Type<Dynamic<JsonElement>>) schema.require(type);
    }

    @SuppressWarnings("unchecked")
    private static Dynamic<JsonElement> gson(Dynamic<?> data) {
        return (Dynamic<JsonElement>) data;
    }

    private static final class DeclaredSchema extends Schema {

        private final TypeTemplate settings;

        private DeclaredSchema(int version, TypeTemplate settings) {
            super(version, null);
            this.settings = settings;
        }

        @Override
        protected TypeRegistry createTypeRegistry() {
            return new SimpleTypeRegistry();
        }

        @Override
        protected void registerTypes() {
            registerType(DocsMigrations.SETTINGS, this.settings);
        }
    }

    private static final class OneRule extends SchemaDataFix {

        private final Function<Schema, TypeRewriteRule> rule;

        private OneRule(SchemaRegistry schemas, Function<Schema, TypeRewriteRule> rule) {
            super("one-rule", new DataVersion(1), new DataVersion(2), schemas);
            this.rule = rule;
        }

        @Override
        protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
            return this.rule.apply(inputSchema);
        }
    }
}
