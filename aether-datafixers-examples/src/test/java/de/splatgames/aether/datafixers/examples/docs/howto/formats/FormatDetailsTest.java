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

package de.splatgames.aether.datafixers.examples.docs.howto.formats;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.fasterxml.jackson.dataformat.toml.TomlMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.DynamicOps;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.codec.json.jackson.JacksonJsonOps;
import de.splatgames.aether.datafixers.codec.toml.jackson.JacksonTomlOps;
import de.splatgames.aether.datafixers.codec.xml.jackson.JacksonXmlOps;
import de.splatgames.aether.datafixers.codec.yaml.jackson.JacksonYamlOps;
import de.splatgames.aether.datafixers.codec.yaml.snakeyaml.SnakeYamlOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.examples.docs.howto.MigrateJacksonJson;
import de.splatgames.aether.datafixers.examples.docs.howto.MigrateJacksonYaml;
import de.splatgames.aether.datafixers.examples.docs.howto.MigrateSnakeYaml;
import de.splatgames.aether.datafixers.examples.docs.howto.MigrateToml;
import de.splatgames.aether.datafixers.examples.docs.howto.MigrateXml;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameThemeRule;
import de.splatgames.aether.datafixers.examples.docs.howto.ZoomToFactor;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FormatDetailsTest {

    private final AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new RenameTheme<>());

    @Test
    void gsonKeepsNullAndPlainText() {
        assertThat(GsonSettings.migrate(fixer, DocsFiles.text("howto/formats/gson-before.json")))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/gson-after.json"));

        JsonElement data = JsonParser.parseString("{\"lastFile\":null,\"title\":\"Tom's notes\"}");
        assertThat(new Gson().toJson(data)).isEqualTo("{\"title\":\"Tom\\u0027s notes\"}");
        assertThat(JsonParser.parseString("// note\n{a: 1}").toString()).isEqualTo("{\"a\":1}");
        assertThat(JsonParser.parseString("").isJsonNull()).isTrue();
        assertThatThrownBy(() -> JsonParser.parseString("{\"a\":1"))
                .isInstanceOf(JsonSyntaxException.class);
        assertThat(JsonParser.parseString("{\"n\":1.10,\"id\":9007199254740993}").toString())
                .isEqualTo("{\"n\":1.10,\"id\":9007199254740993}");
    }

    @Test
    void jacksonDecimalsDependOnTheMapper() throws Exception {
        String before = DocsFiles.text("howto/formats/jackson-decimals-before.json");

        assertThat(MigrateJacksonJson.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/jackson-decimals-after.json"));
        assertThat(JacksonSettings.rewrite(fixer, before))
                .contains("\"zoom\" : 1.10").contains("0.12345678901234567890");
        assertThat(JacksonSettings.load(fixer, "{\"colorScheme\":\"dark\",\"fontSize\":14}"))
                .isEqualTo(new JacksonSettings.EditorSettings("dark", 14));
        assertThatThrownBy(() -> JacksonSettings.load(fixer, "{\"fontSize\":14,\"lastFile\":\"a.md\"}"))
                .isInstanceOf(UnrecognizedPropertyException.class);
        assertThatThrownBy(() -> JacksonSettings.load(fixer, "{\"fontSize\":14} {}"))
                .isInstanceOf(IOException.class);
        assertThat(JacksonJsonOps.INSTANCE.mapper().readTree("{\"a\":1} {}")).hasToString("{\"a\":1}");
        assertThat(JacksonJsonOps.INSTANCE.mapper().readTree("").isMissingNode()).isTrue();
        assertThatThrownBy(() -> JacksonJsonOps.INSTANCE.mapper().readTree("// note\n{}"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void snakeYamlReadsValuesByYamlRules() {
        String before = DocsFiles.text("howto/formats/snakeyaml-values-before.yml");

        assertThat(MigrateSnakeYaml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/snakeyaml-values-after.yml"));
        assertThatThrownBy(() -> MigrateSnakeYaml.migrate(fixer, "a: 1\n---\nb: 2"))
                .hasMessageContaining("expected a single document");
        assertThat((Object) new Yaml().load("")).isNull();
        assertThat(MigrateSnakeYaml.migrate(fixer, "a: 01234\nb: \"01234\"\nc: 0.12345678901234567890"))
                .isEqualTo("a: 668\nb: '01234'\nc: 0.12345678901234568\n");
        assertThat((Object) new Yaml(new SafeConstructor(new LoaderOptions())).load("2024-01-02"))
                .isInstanceOf(Date.class);
    }

    @Test
    void snakeYamlNullNeedsWrapForFixesWithoutRules() {
        Dynamic<Object> plain = new Dynamic<>(SnakeYamlOps.INSTANCE, new Yaml().load("colorScheme: null"));
        TaggedDynamic settings = new TaggedDynamic(DocsMigrations.SETTINGS, plain);

        assertThat(fixer.update(settings, new DataVersion(1), new DataVersion(2)).value().value())
                .hasToString("{colorScheme=null}");
        assertThat(MigrateSnakeYaml.migrate(fixer, "colorScheme: null")).isEqualTo("theme: null\n");
    }

    @Test
    void snakeYamlSamplesKeepEveryText() {
        // The dumper of the samples escapes control characters instead of writing them as !!binary
        assertThat(MigrateSnakeYaml.migrate(fixer, "a: \"x\\x01y\"")).isEqualTo("a: \"x\\x01y\"\n");
        DumperOptions block = new DumperOptions();
        block.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        Yaml plain = new Yaml(new SafeConstructor(new LoaderOptions()), new Representer(block), block);
        assertThat(plain.dump(Map.of("a", "x\u0001y"))).contains("!!binary");

        // Without the quotes, NEL is read back as a line feed; without "---", a leading U+FEFF is lost
        Map<String, Object> texts = new LinkedHashMap<>();
        texts.put("\uFEFFfirst", "x");
        for (String text : List.of("a\u0001b", "a\u007Fb", "a\u0085b", "\u0085", "a\u2028b", "a\u2029b",
                "\uFEFFb", "tab\tand\nline")) {
            texts.put("k" + texts.size(), text);
            texts.put(text, "v" + texts.size());
        }
        assertThat(SnakeYamlText.load(SnakeYamlText.dump(texts))).isEqualTo(texts);
        assertThat((Object) plain.load(plain.dump(Map.of("k", "a\u0085b")))).isEqualTo(Map.of("k", "a\nb"));
        assertThat((Object) plain.load(plain.dump(Map.of("\uFEFFk", "v")))).isEqualTo(Map.of("k", "v"));
    }

    @Test
    void snakeYamlSampleKeepsEveryDigit() {
        String before = "a: 1.0e+20000\nb: 1.0e-400\nc: 0.1000000000000000000001\nd: 1.10\ne: -0.0\nf: .inf\n";

        // Without the sample, SnakeYAML reads every decimal as a double
        Map<String, Object> asDoubles = new Yaml().load(before);
        assertThat(asDoubles).containsEntry("a", Double.POSITIVE_INFINITY).containsEntry("b", 0.0)
                .containsEntry("c", 0.1);

        Object loaded = SnakeYamlDecimals.load(before);
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("a", new BigDecimal("1.0e+20000"));
        expected.put("b", new BigDecimal("1.0e-400"));
        expected.put("c", new BigDecimal("0.1000000000000000000001"));
        expected.put("d", 1.1);
        expected.put("e", -0.0);
        expected.put("f", Double.POSITIVE_INFINITY);
        assertThat(loaded).isEqualTo(expected);
        assertThat(SnakeYamlDecimals.dump(loaded))
                .isEqualTo("a: 1.0E+20000\nb: 1.0E-400\nc: 0.1000000000000000000001\nd: 1.1\ne: -0.0\nf: .inf\n");
        assertThat(SnakeYamlDecimals.load(SnakeYamlDecimals.dump(loaded))).isEqualTo(expected);
    }

    @Test
    void jacksonYamlDoesNotResolveAliases() throws Exception {
        String before = DocsFiles.text("howto/formats/jackson-yaml-alias-before.yml");

        assertThat(MigrateJacksonYaml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/jackson-yaml-alias-after.yml"));
        assertThat(JacksonYamlOps.INSTANCE.mapper().readTree("a: 1\n---\nb: 2"))
                .hasToString("{\"a\":1}");
        assertThat(JacksonYamlOps.INSTANCE.mapper().readTree("at: 12:30\nday: 2024-01-02"))
                .hasToString("{\"at\":\"12:30\",\"day\":\"2024-01-02\"}");
        assertThat(MigrateJacksonYaml.migrate(fixer,
                "a: yes\nb: 1.10\nc: 01234\nd: 0.12345678901234567890"))
                .isEqualTo("---\na: true\nb: 1.1\nc: 668\nd: 0.12345678901234568\n");
    }

    @Test
    void ownYamlMapperKeepsTextAndDecimals() throws Exception {
        String before = DocsFiles.text("howto/formats/plain-yaml-before.yml");
        String after = DocsFiles.text("howto/formats/plain-yaml-after.yml");
        assertThat(PlainYaml.migrate(fixer, before)).isEqualToIgnoringNewLines(after);

        String text = "a: \"0x1F\"\nb: \"1e3\"\nc: \"1_000\"\nd: \"12:30\"\n"
                + "e: \"2024-01-02\"\nf: \"yes\"\ng: \"01234\"\n";
        assertThat(PlainYaml.migrate(fixer, text)).isEqualTo(text);
        assertThat(MigrateJacksonYaml.migrate(fixer, text)).isEqualTo("---\n" + text);
        Map<String, Object> values = new Yaml().load(PlainYaml.migrate(fixer, text));
        assertThat(values.values()).allMatch(String.class::isInstance);
    }

    @Test
    void tomlChangesTheLayout() throws Exception {
        String before = DocsFiles.text("howto/formats/toml-layout-before.toml");

        assertThat(MigrateToml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/toml-layout-after.toml"));
        assertThatThrownBy(() -> JacksonTomlOps.INSTANCE.mapper().readTree("a = 1\na = 2"))
                .isInstanceOf(IOException.class);
        assertThat(JacksonTomlOps.INSTANCE.mapper().readTree("")).hasToString("{}");
        assertThat(JacksonTomlOps.INSTANCE.mapper().readTree("# theme = 'dark'")).hasToString("{}");
        assertThat(MigrateToml.migrate(fixer, "a = 0.12345678901234567891"))
                .contains("0.12345678901234567891");
    }

    @Test
    void xmlTurnsAttributesIntoElements() throws Exception {
        String before = DocsFiles.text("howto/formats/xml-layout-before.xml");

        assertThat(MigrateXml.migrate(fixer, before))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/xml-layout-after.xml"));
        assertThat(JacksonXmlOps.INSTANCE.mapper().writer().withRootName("settings")
                .writeValueAsString(JacksonJsonOps.INSTANCE.mapper().readTree("{\"a\":[],\"b\":null}")))
                .isEqualTo("<settings><b/></settings>");
        assertThatThrownBy(() -> JacksonXmlOps.INSTANCE.mapper().readTree(""))
                .isInstanceOf(IOException.class);
    }

    @Test
    void xmlTextBesideAnAttributeHasNoName() throws Exception {
        assertThat(new XmlMapper().readTree("<settings><zoom unit=\"percent\">125</zoom></settings>"))
                .hasToString("{\"zoom\":{\"unit\":\"percent\",\"\":\"125\"}}");
    }

    @Test
    void xmlLosesOrderAndNamespaces() throws Exception {
        assertThat(MigrateXml.migrate(fixer, "<?xml version=\"1.0\"?><settings xmlns=\"urn:x\" "
                + "xmlns:e=\"urn:e\"><e:a>1</e:a><b>2</b><e:a>3</e:a></settings>"))
                .isEqualToIgnoringNewLines("<settings>\n  <a>1</a>\n  <a>3</a>\n  <b>2</b>\n</settings>");
    }

    @Test
    void xmlCannotKeepEveryJsonValue() throws Exception {
        String xml = JacksonXmlOps.INSTANCE.mapper().writer().withRootName("settings")
                .writeValueAsString(JacksonJsonOps.INSTANCE.mapper()
                        .readTree("{\"n\":14,\"one\":[\"a\"],\"none\":[],\"empty\":null}"));
        assertThat(JacksonXmlOps.INSTANCE.mapper().readTree(xml))
                .hasToString("{\"n\":\"14\",\"one\":\"a\",\"empty\":\"\"}");
    }

    @Test
    void xmlNumbersAreText() throws Exception {
        AetherDataFixer zoom = DocsMigrations.fixer(schemas -> new XmlZoomToFactor<>());

        assertThat(MigrateXml.migrate(zoom, DocsFiles.text("howto/formats/xml-zoom-before.xml")))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/xml-zoom-after.xml"));
        assertThat(MigrateXml.migrate(zoom, "<settings><zoom>wide</zoom></settings>"))
                .contains("<zoom>wide</zoom>");

        JsonNode tree = JacksonXmlOps.INSTANCE.mapper()
                .readTree("<settings><zoom>125</zoom><autoSave>true</autoSave></settings>");
        Dynamic<JsonNode> settings = new Dynamic<>(JacksonXmlOps.INSTANCE, tree);
        assertThat(settings.get("zoom").asInt().result()).isEmpty();
        assertThat(settings.get("autoSave").asBoolean().result()).isEmpty();
    }

    @Test
    void xmlListsWithOneEntryAreNoLists() throws Exception {
        AetherDataFixer rename = DocsMigrations.fixer(schemas -> new XmlRenameFilePath<>());

        assertThat(MigrateXml.migrate(rename, DocsFiles.text("howto/formats/xml-files-before.xml")))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/xml-files-after.xml"));
        assertThat(MigrateXml.migrate(rename,
                "<settings><file><path>notes.md</path></file><file><path>todo.md</path></file></settings>"))
                .contains("<location>notes.md</location>").contains("<location>todo.md</location>");
        assertThat(MigrateXml.migrate(rename, "<settings><zoom>1</zoom></settings>"))
                .contains("<zoom>1</zoom>");
    }

    @Test
    void oneSetOfMigrationsServesEachFormat() throws Exception {
        AetherDataFixer yaml = new DataFixerRuntimeFactory().create(
                SettingsMigrations.CURRENT, new SettingsMigrations(JacksonYamlOps.INSTANCE));

        assertThat(MigrateJacksonYaml.migrate(yaml, DocsFiles.text("formats/jackson-yaml-before.yml")))
                .isEqualTo(DocsFiles.text("formats/jackson-yaml-after.yml"));
    }

    @Test
    void theRuleDecidesTheFormatOfTheResult() throws Exception {
        JsonNode old = JacksonYamlOps.INSTANCE.mapper().readTree("colorScheme: dark");
        TaggedDynamic settings = new TaggedDynamic(
                DocsMigrations.SETTINGS, new Dynamic<>(JacksonYamlOps.INSTANCE, old));
        AetherDataFixer gson = DocsMigrations.fixer(
                schemas -> new RenameThemeRule(schemas, GsonOps.INSTANCE));

        TaggedDynamic mixed = gson.update(settings, new DataVersion(1), new DataVersion(2));
        TaggedDynamic plain = fixer.update(settings, new DataVersion(1), new DataVersion(2));

        assertThat(mixed.value().value()).isInstanceOf(JsonObject.class);
        assertThat(plain.value().value()).isInstanceOf(JsonNode.class);
        assertThatThrownBy(() -> JacksonYamlOps.INSTANCE.mapper()
                .writeValueAsString(mixed.value().value())).isInstanceOf(IOException.class);
        for (ObjectMapper mapper : List.of(JacksonJsonOps.INSTANCE.mapper(),
                JacksonTomlOps.INSTANCE.mapper(), JacksonXmlOps.INSTANCE.mapper())) {
            assertThatThrownBy(() -> mapper.writeValueAsString(mixed.value().value()))
                    .isInstanceOf(IOException.class);
        }
        assertThat(new Yaml().dump(mixed.value().value()))
                .contains("com.google.gson.JsonObject").doesNotContain("dark");
    }

    @Test
    void aJacksonRuleDoesNotWorkWithGson() {
        String saved = GsonSettings.migrate(ruleFor(JacksonJsonOps.INSTANCE), "{\"colorScheme\":\"dark\"}");

        assertThat(JsonParser.parseString(saved).getAsJsonObject().has("theme")).isFalse();
        assertThat(saved).contains("_children");
    }

    @Test
    void readsYamlOnceAndJsonFromThenOn(@TempDir Path folder) throws Exception {
        AetherDataFixer gson = DocsMigrations.fixer(
                schemas -> new RenameThemeRule(schemas, GsonOps.INSTANCE));
        JsonElement expected = JsonParser.parseString(DocsFiles.text("howto/formats/switch-after.json"));

        Files.writeString(folder.resolve("settings.yml"), DocsFiles.text("howto/formats/switch-before.yml"));
        assertThat(SettingsLoader.load(gson, folder)).isEqualTo(expected);
        assertThat(SettingsLoader.load(gson, folder).toString()).contains("\"fontSize\":14,");

        Files.writeString(folder.resolve("settings.json"), "{\"version\":1,\"colorScheme\":\"light\"}");
        assertThat(SettingsLoader.load(gson, folder)).hasToString("{\"version\":2,\"theme\":\"light\"}");
    }

    @Test
    void convertedDataIsNotMigratedAgain(@TempDir Path folder) throws Exception {
        AetherDataFixer zoom = DocsMigrations.fixer(ZoomToFactor::new);
        Files.writeString(folder.resolve("settings.yml"), "version: 1\nzoom: 125\n");

        JsonObject first = SettingsLoader.load(zoom, folder);
        assertThat(first).isEqualTo(JsonParser.parseString("{\"version\":2,\"zoom\":1.25}"));

        Files.writeString(folder.resolve("settings.json"), first.toString());
        assertThat(SettingsLoader.load(zoom, folder)).isEqualTo(first);
    }

    @Test
    void unusualFiles() throws Exception {
        assertThat(JsonParser.parseString("{\"a\":1,\"a\":2}")).hasToString("{\"a\":2}");
        assertThat(JacksonJsonOps.INSTANCE.mapper().readTree("{\"a\":1,\"a\":2}")).hasToString("{\"a\":2}");
        assertThat(JacksonYamlOps.INSTANCE.mapper().readTree("a: 1\na: 2")).hasToString("{\"a\":2}");
        assertThat((Object) new Yaml().load("a: 1\na: 2")).hasToString("{a=2}");
        assertThat(JacksonYamlOps.INSTANCE.mapper().readTree("").isMissingNode()).isTrue();
        assertThat(JacksonXmlOps.INSTANCE.mapper().readTree(
                "<s xmlns:e=\"urn:e\"><e:a>1</e:a><a>2</a><b/></s>"))
                .hasToString("{\"a\":[\"1\",\"2\"],\"b\":\"\"}");
    }

    @Test
    void onlyGsonComparesNumbersByValue() {
        assertThat(GsonOps.INSTANCE.createInt(5)).isEqualTo(GsonOps.INSTANCE.createLong(5));
        assertThat(JacksonJsonOps.INSTANCE.createInt(5)).isNotEqualTo(JacksonJsonOps.INSTANCE.createLong(5));
        assertThat(SnakeYamlOps.INSTANCE.createInt(5)).isNotEqualTo(SnakeYamlOps.INSTANCE.createLong(5));
        assertThat(JsonParser.parseString("1")).isEqualTo(JsonParser.parseString("1.0"));
        assertThat(JsonParser.parseString("9007199254740993"))
                .isEqualTo(JsonParser.parseString("9007199254740992"));
    }

    @Test
    void rulesKeepTheOtherValues() throws Exception {
        assertThat(GsonSettings.migrate(ruleFor(GsonOps.INSTANCE),
                DocsFiles.text("howto/formats/gson-before.json")))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/gson-after.json"));
        assertThat(JacksonSettings.rewrite(ruleFor(JacksonJsonOps.INSTANCE),
                DocsFiles.text("howto/formats/jackson-decimals-before.json")))
                .contains("\"zoom\" : 1.10").contains("0.12345678901234567890");
        assertThat(MigrateSnakeYaml.migrate(ruleFor(SnakeYamlOps.INSTANCE),
                DocsFiles.text("formats/snakeyaml-before.yml")))
                .isEqualToIgnoringNewLines(DocsFiles.text("formats/snakeyaml-after.yml"));
        assertThat(MigrateToml.migrate(ruleFor(JacksonTomlOps.INSTANCE),
                DocsFiles.text("howto/formats/toml-layout-before.toml")))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/toml-layout-after.toml"));
        assertThat(MigrateXml.migrate(ruleFor(JacksonXmlOps.INSTANCE),
                DocsFiles.text("howto/formats/xml-layout-before.xml")))
                .isEqualToIgnoringNewLines(DocsFiles.text("howto/formats/xml-layout-after.xml"));
    }

    @Test
    void aRuleKeepsTheDigitsOfDecimals() throws Exception {
        assertThat(PlainYaml.migrate(ruleFor(JacksonYamlOps.INSTANCE),
                "colorScheme: dark\nzoom: 1.10\nlong: 0.12345678901234567890\n"))
                .contains("zoom: 1.10\n").contains("long: 0.12345678901234567890\n");
        assertThat(MigrateToml.migrate(ruleFor(JacksonTomlOps.INSTANCE),
                "colorScheme = 'dark'\nratio = 2.0\nzoom = 1.10\nlong = 0.12345678901234567891"))
                .contains("ratio = 2.0").contains("zoom = 1.10").contains("0.12345678901234567891");
    }

    @Test
    void aNewTomlMapperChangesDecimalsAndEmptyDocuments() throws Exception {
        TomlMapper mapper = new TomlMapper();
        ObjectMapper shared = JacksonTomlOps.INSTANCE.mapper();

        assertThat(mapper.writeValueAsString(mapper.readTree("a = 2.0"))).isEqualTo("a = 2\n");
        assertThat(shared.writeValueAsString(shared.readTree("a = 2.0"))).isEqualTo("a = 2.0\n");
        String empty = mapper.writeValueAsString(mapper.readTree(""));
        assertThatThrownBy(() -> mapper.readTree(empty)).isInstanceOf(IOException.class);
        assertThat(shared.writeValueAsString(shared.readTree(""))).isBlank();
    }

    @Test
    void aFieldSetToNullIsNotInTheTomlFile() throws Exception {
        JsonNode tree = JacksonTomlOps.INSTANCE.mapper().readTree("theme = 'dark'\nzoom = 1");
        Dynamic<JsonNode> settings = new Dynamic<>(JacksonTomlOps.INSTANCE, tree);

        assertThat(JacksonTomlOps.INSTANCE.mapper()
                .writeValueAsString(settings.set("theme", settings.empty()).value()))
                .doesNotContain("theme").contains("zoom = 1");
    }

    @Test
    void conversionsKeepWholeNumbersDatesAndSets() {
        Object loaded = SnakeYamlOps.wrap(new Yaml().load(
                "{n: 14, a: null, d: 2024-01-02, b: !!binary aGk=, s: !!set {x}}"));
        Dynamic<Object> yaml = new Dynamic<>(SnakeYamlOps.INSTANCE, loaded);

        assertThat(yaml.convert(GsonOps.INSTANCE).value()).hasToString(
                "{\"n\":14,\"a\":null,\"d\":\"2024-01-02\",\"b\":\"aGk=\",\"s\":[\"x\"]}");
        assertThat(yaml.convert(JacksonTomlOps.INSTANCE).value()).hasToString(
                "{\"n\":14,\"d\":\"2024-01-02\",\"b\":\"aGk=\",\"s\":[\"x\"]}");
        Dynamic<JsonElement> gson = new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString("{\"n\":14}"));
        assertThat(Stream.of(JacksonJsonOps.INSTANCE, JacksonYamlOps.INSTANCE, JacksonTomlOps.INSTANCE,
                JacksonXmlOps.INSTANCE, SnakeYamlOps.INSTANCE))
                .allSatisfy(ops -> assertThat(gson.convert(ops).get("n").value()).hasToString("14"));
    }

    @Test
    void aRuleKeepsYamlDates() {
        String saved = MigrateSnakeYaml.migrate(ruleFor(SnakeYamlOps.INSTANCE),
                "colorScheme: dark\nsince: 2024-01-02\ndays: [2024-01-02]");
        Map<String, Object> values = new Yaml().load(saved);

        assertThat(saved).contains("since: 2024-01-02T00:00:00Z").doesNotContain("null");
        assertThat(values.get("since")).isInstanceOf(Date.class);
        assertThat(values.get("days")).isEqualTo(List.of(values.get("since")));
    }

    private static AetherDataFixer ruleFor(DynamicOps<?> ops) {
        return DocsMigrations.fixer(schemas -> new RenameThemeRule(schemas, ops));
    }
}
