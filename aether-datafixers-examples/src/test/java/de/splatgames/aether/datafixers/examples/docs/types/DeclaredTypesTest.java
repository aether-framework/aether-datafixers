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

package de.splatgames.aether.datafixers.examples.docs.types;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dsl.DSL;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.api.type.template.TypeFamily;
import de.splatgames.aether.datafixers.api.type.template.TypeTemplate;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.schema.SimpleSchemaRegistry;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameColorScheme;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.schematools.introspection.FieldInfo;
import de.splatgames.aether.datafixers.schematools.introspection.TypeIntrospector;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeclaredTypesTest {

    @Test
    void theDeclarationFitsTheData() {
        assertThat(fits(EditorTypes.settings(), DocsFiles.text("howto/typed/declared.json"))).isTrue();
        assertThat(fits(EditorTypes.panel(), DocsFiles.text("howto/typed/panel.json"))).isTrue();
    }

    @Test
    void ignoresFieldsThatAreNotDeclared() {
        assertThat(fits(EditorTypes.window(), "{\"width\":1,\"height\":2,\"x\":3}")).isTrue();
    }

    @Test
    void checksAnOptionalFieldThatIsThere() {
        assertThat(fits(EditorTypes.window(), "{\"width\":1,\"height\":2}")).isTrue();
        assertThat(fits(EditorTypes.window(), "{\"width\":1,\"height\":2,\"title\":3}")).isFalse();
    }

    @Test
    void checksTheKindButNotItsFields() {
        assertThat(fits(EditorTypes.panel(), "{\"kind\":\"terminal\"}")).isTrue();
        assertThat(fits(EditorTypes.panel(), "{\"kind\":\"outline\"}")).isFalse();
        assertThat(fits(EditorTypes.panel(), "{\"shell\":\"bash\"}")).isFalse();
    }

    @Test
    void theToolsSeeTheFieldsOfEveryKind() {
        assertThat(TypeIntrospector.extractFields(EditorTypes.panel().apply(TypeFamily.empty())))
                .extracting(FieldInfo::name)
                .contains("shell", "live");
    }

    @Test
    void theSchemasHoldTheDeclarations() {
        Schema described = new DescribedSchema();
        Schema fields = new FieldsSchemaV1();

        assertThat(reads(described, DocsFiles.text("howto/typed/declared.json"))).isTrue();
        assertThat(reads(described, "{\"theme\":\"dark\"}")).isFalse();
        assertThat(described.require(new TypeReference("keymap"))).isNotNull();
        assertThat(reads(fields, "{\"colorScheme\":\"dark\",\"fontSize\":14}")).isTrue();
        assertThat(reads(fields, "{\"colorScheme\":3,\"fontSize\":14}")).isFalse();
        assertThat(reads(fields, "{\"colorScheme\":\"dark\",\"fontSize\":\"14\"}")).isFalse();
    }

    @Test
    void aFixWithRulesGetsTheDataAsItIs() {
        SimpleSchemaRegistry schemas = new SimpleSchemaRegistry();
        schemas.register(new FieldsSchemaV1());
        schemas.register(new EditorSchemas.Version2(null));
        AetherDataFixer fixer = new DataFixerRuntimeFactory().create(new DataVersion(2), new DataFixerBootstrap() {
            @Override
            public void registerSchemas(SchemaRegistry registry) {
            }

            @Override
            public void registerFixes(FixRegistrar fixes) {
                fixes.register(new TypeReference("settings"), new RenameColorScheme(schemas));
            }
        });
        TaggedDynamic old = new TaggedDynamic(new TypeReference("settings"), new Dynamic<>(GsonOps.INSTANCE,
                JsonParser.parseString("{\"colorScheme\":3,\"fontSize\":\"14\",\"x\":1}")));
        assertThat(fixer.update(old, new DataVersion(1), new DataVersion(2)).value().value())
                .isEqualTo(JsonParser.parseString("{\"fontSize\":\"14\",\"x\":1,\"theme\":3}"));
    }

    @Test
    void severalMistakesGiveAMessageThatNamesAtLeastOne() {
        Dynamic<JsonElement> data = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{\"width\":\"wide\"}"));
        assertThat(EditorTypes.window().apply(TypeFamily.empty()).read(data).error())
                .hasValueSatisfying(message -> assertThat(message).contains("Not a number: string"));
    }

    @Test
    void aTypeCanContainItself() {
        TypeTemplate folder = DSL.recursive("folder", self -> DSL.and(
                DSL.field("name", DSL.string()),
                DSL.optionalField("folder", self)));
        assertThat(fits(folder, "{\"name\":\"a\",\"folder\":{\"name\":\"b\"}}")).isTrue();
        assertThat(fits(folder, "{\"name\":\"a\",\"folder\":{\"name\":7}}")).isFalse();
    }

    @Test
    void aListReportsEveryWrongEntry() {
        Dynamic<JsonElement> data = new Dynamic<>(GsonOps.INSTANCE,
                JsonParser.parseString("{\"theme\":\"dark\",\"recent\":[1,\"a.md\",2],"
                        + "\"window\":{\"width\":1,\"height\":2}}"));

        assertThat(EditorTypes.settings().apply(TypeFamily.empty()).read(data).error())
                .hasValueSatisfying(message -> assertThat(message)
                        .containsSubsequence("Not a string: number", "Not a string: number"));
    }

    private static boolean reads(Schema schema, String json) {
        return schema.require(new TypeReference("settings")).codec()
                .parse(new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json))).isSuccess();
    }

    private static boolean fits(TypeTemplate template, String json) {
        Dynamic<JsonElement> data = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
        return template.apply(TypeFamily.empty()).read(data).isSuccess();
    }
}
