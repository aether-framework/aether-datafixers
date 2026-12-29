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

package de.splatgames.aether.datafixers.examples.docs.howto.operate;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.api.TypeReference;
import de.splatgames.aether.datafixers.api.bootstrap.DataFixerBootstrap;
import de.splatgames.aether.datafixers.api.dynamic.Dynamic;
import de.splatgames.aether.datafixers.api.dynamic.TaggedDynamic;
import de.splatgames.aether.datafixers.api.fix.FixRegistrar;
import de.splatgames.aether.datafixers.api.rewrite.Rules;
import de.splatgames.aether.datafixers.api.rewrite.TypeRewriteRule;
import de.splatgames.aether.datafixers.api.schema.Schema;
import de.splatgames.aether.datafixers.api.schema.SchemaRegistry;
import de.splatgames.aether.datafixers.codec.json.gson.GsonOps;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.core.bootstrap.DataFixerRuntimeFactory;
import de.splatgames.aether.datafixers.core.fix.SchemaDataFix;
import de.splatgames.aether.datafixers.examples.docs.howto.RenameTheme;
import de.splatgames.aether.datafixers.examples.docs.howto.SettingsStore;
import de.splatgames.aether.datafixers.examples.docs.howto.ZoomToFactor;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import de.splatgames.aether.datafixers.examples.docs.tutorial.part4.SettingsSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OperateSamplesTest {

    private final AetherDataFixer rename = DocsMigrations.fixer(schemas -> new RenameTheme<>());

    @TempDir
    private Path directory;

    @Test
    void theNewVersionIsStoredWithTheData() {
        AetherDataFixer fixer = DocsMigrations.fixer(ZoomToFactor::new);

        JsonObject migrated = StoredVersion.migrate(fixer, json("zoom-stored.json"));

        assertThat(text(migrated)).isEqualTo(file("zoom-migrated.json"));
        assertThat(StoredVersion.migrate(fixer, migrated)).isEqualTo(migrated);
    }

    @Test
    void aSecondRunOnWronglyLabelledDataDamagesIt() {
        AetherDataFixer fixer = DocsMigrations.fixer(ZoomToFactor::new);

        JsonObject damaged = StoredVersion.migrate(fixer, json("zoom-wrong-label.json"));

        assertThat(text(damaged)).isEqualTo(file("zoom-damaged.json"));
    }

    @Test
    void aFileInTheNewShapeWithoutAVersionOnlyGetsTheNumber() throws Exception {
        Path file = DocsFiles.copy("howto/operate/adopt-newer-before.json", directory);

        SettingsStore.load(rename, file);

        assertThat(Files.readString(file) + "\n").isEqualTo(file("adopt-newer-after.json"));
    }

    @Test
    void loadRefusesNewerSettingsAndLeavesTheFileAlone() throws Exception {
        String newer = "{\"theme\":\"dark\",\"version\":7}";
        Path file = Files.writeString(directory.resolve("settings.json"), newer);

        assertThatThrownBy(() -> SettingsStore.load(rename, file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("version 7");
        assertThat(file).hasContent(newer);
    }

    @Test
    void savingKeepsNullFields() throws Exception {
        Path file = Files.writeString(directory.resolve("settings.json"),
                "{\"colorScheme\":\"dark\",\"font\":null}");

        SettingsStore.load(rename, file);

        assertThat(Files.readString(file)).contains("\"font\": null");
    }

    @Test
    void theReleaseLeadsToTheDataVersion() {
        assertThat(Releases.dataVersionOf("1.1")).isEqualTo(new DataVersion(1));
        assertThat(Releases.dataVersionOf("1.2")).isEqualTo(new DataVersion(2));
        assertThatThrownBy(() -> Releases.dataVersionOf("0.9"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBatchReportsFailuresAndCanRunAgain() throws Exception {
        Files.writeString(directory.resolve("ada.json"), "{\"colorScheme\":\"dark\"}");
        Files.writeString(directory.resolve("ben.json"), "{\"colorScheme\":");
        Files.writeString(directory.resolve("eve.json"), "{\"theme\":\"light\",\"version\":2}");

        assertThat(FolderCheck.countVersions(directory) + "\n").isEqualTo(file("count-before.txt"));
        String first = DocsFiles.output(() -> FolderCheck.run(rename, directory));
        assertThat(first).isEqualTo(file("batch-output.txt"));
        assertThat(FolderCheck.countVersions(directory) + "\n").isEqualTo(file("count-after.txt"));

        String migrated = Files.readString(directory.resolve("ada.json"));
        assertThat(DocsFiles.output(() -> FolderCheck.run(rename, directory))).isEqualTo(first);
        assertThat(directory.resolve("ada.json")).hasContent(migrated);
    }

    @Test
    void aCorrectingFixReachesFilesThatRanTheReleasedOne() {
        AetherDataFixer released = DocsMigrations.fixer(AutoSaveToBoolean::new);
        JsonObject version2 = StoredVersion.migrate(released, json("released-version-1.json"));
        assertThat(text(version2)).isEqualTo(file("released-version-2.json"));

        AetherDataFixer corrected = new DataFixerRuntimeFactory()
                .create(new DataVersion(3), new Corrected());
        assertThat(text(StoredVersion.migrate(corrected, json("released-version-1.json"))))
                .isEqualTo(file("released-version-3.json"));
        assertThat(text(StoredVersion.migrate(corrected, version2)))
                .isEqualTo(file("released-version-3.json"));
    }

    @Test
    void aLiteralDefaultIsAdded() {
        assertThat(DocsMigrations.migrate(AddFontSize::new, "{}")).contains("\"fontSize\": 14");
    }

    @Test
    void theCopyOfTheOldVersionCanBeRestored() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        String before = Files.readString(file);
        SettingsStore.load(rename, file);
        String after = Files.readString(file);

        Path copy = directory.resolve("settings.json.v1");
        RestoreSettings.restore(file, copy);

        assertThat(Files.readString(file)).isEqualTo(before);
        assertThat(Files.readString(copy)).isEqualTo(before);
        assertThat(directory.resolve("settings.json.newer")).hasContent(after);
        assertThatThrownBy(() -> RestoreSettings.restore(
                file, directory.resolve("settings.json.v5"))).isInstanceOf(IOException.class);
        assertThat(Files.readString(file)).isEqualTo(before);
    }

    @Test
    void aSecondRestoreLosesNothing() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        String before = Files.readString(file);
        SettingsStore.load(rename, file);
        String after = Files.readString(file);
        Path copy = directory.resolve("settings.json.v1");

        RestoreSettings.restore(file, copy);
        RestoreSettings.restore(file, copy);

        assertThat(Files.readString(file)).isEqualTo(before);
        assertThat(directory.resolve("settings.json.newer")).hasContent(after);
        assertThat(directory.resolve("settings.json.newer.2")).doesNotExist();

        String changed = "{\"colorScheme\":\"blue\"}"; // work in the older release
        Files.writeString(file, changed);
        RestoreSettings.restore(file, copy);
        assertThat(Files.readString(file)).isEqualTo(before);
        assertThat(directory.resolve("settings.json.newer")).hasContent(after);
        assertThat(directory.resolve("settings.json.newer.2")).hasContent(changed);
    }

    @Test
    void aStoppedRestoreCanRunAgain() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        String before = Files.readString(file);
        SettingsStore.load(rename, file);
        Path newer = directory.resolve("settings.json.newer");
        Files.copy(file, newer); // stopped after the newer file was kept
        Path copy = directory.resolve("settings.json.v1");

        RestoreSettings.restore(file, copy);

        assertThat(Files.readString(file)).isEqualTo(before);
        assertThat(directory.resolve("settings.json.newer.2")).doesNotExist();

        Files.delete(file);
        RestoreSettings.restore(file, copy);
        assertThat(Files.readString(file)).isEqualTo(before);
    }

    @Test
    void theCountIncludesAFileInAnotherEncoding() throws Exception {
        Files.write(directory.resolve("ada.json"),
                "{\"theme\":\"gr\u00fcn\"}".getBytes(StandardCharsets.ISO_8859_1));

        assertThat(FolderCheck.countVersions(directory)).containsOnlyKeys("unreadable");
    }

    @Test
    void aFixCanUndoAnEarlierChange() {
        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(new DataVersion(3), new Undo());

        assertThat(text(StoredVersion.migrate(fixer, json("undo-before.json"))))
                .isEqualTo(file("undo-after.json"));
    }

    @Test
    void theFirstReleaseReadsBothVersions() throws Exception {
        JsonObject older = FirstRelease.toVersion1(json("rollout-new.json"), 2);

        assertThat(text(older)).isEqualTo(file("rollout-old.json"));
        assertThat(FirstRelease.toVersion1(older, 1)).isEqualTo(older);
        TaggedDynamic again = rename.update(new TaggedDynamic(SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, older)), new DataVersion(1), new DataVersion(2));
        assertThat(again.value().value()).isEqualTo(json("rollout-new.json"));
        assertThatThrownBy(() -> FirstRelease.toVersion1(json("rollout-new.json"), 3))
                .isInstanceOf(IOException.class);
    }

    @Test
    void dataOlderThanTheOldestFixKeepsItsOldFields() {
        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(RetiredMigrations.CURRENT, new RetiredMigrations());

        JsonObject result = StoredVersion.migrate(fixer, json("retired-before.json"));

        assertThat(text(result)).isEqualTo(file("retired-after.json"));
        assertThatThrownBy(() -> SupportedVersions.requireSupported(new DataVersion(1)))
                .isInstanceOf(IOException.class);
    }

    @Test
    void supportedVersionsPass() throws Exception {
        SupportedVersions.requireSupported(new DataVersion(2));
    }

    @Test
    void theReportHoldsTheTimeOfEachFix() throws Exception {
        TaggedDynamic settings = new TaggedDynamic(DocsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, json("zoom-stored.json")));
        AetherDataFixer fixer = DocsMigrations.fixer(ZoomToFactor::new);

        String output = DocsFiles.output(
                () -> FixDurations.print(fixer, settings, new DataVersion(1)));

        assertThat(output).matches("zoom-to-factor: \\d+ microseconds\\R");
    }

    @Test
    void oneFixerServesSeveralThreads() {
        AetherDataFixer fixer = DocsMigrations.fixer(ZoomToFactor::new);
        List<JsonObject> documents = IntStream.range(0, 1_000).mapToObj(i -> {
            JsonObject document = json("zoom-stored.json");
            document.addProperty("zoom", i);
            return document;
        }).toList();

        List<JsonObject> migrated = ParallelMigration.migrateAll(fixer, documents);

        for (int i = 0; i < 1_000; i++) {
            assertThat(migrated.get(i).get("zoom").getAsDouble()).isEqualTo(i / 100.0);
        }
    }

    @Test
    void aDefaultObjectInAFixIsNotShared() {
        JsonObject window = new JsonObject();
        window.addProperty("width", 1280);
        AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new SchemaDataFix("add-window",
                new DataVersion(1), new DataVersion(2), schemas) {
            private final Dynamic<JsonElement> added = new Dynamic<>(GsonOps.INSTANCE, window);

            @Override
            protected TypeRewriteRule makeRule(Schema input, Schema output) {
                return Rules.addField(GsonOps.INSTANCE, "window", this.added);
            }
        });

        JsonObject first = migrate(fixer);
        first.getAsJsonObject("window").addProperty("width", 1);

        assertThat(migrate(fixer)).hasToString("{\"window\":{\"width\":1280}}");
        assertThat(window).hasToString("{\"width\":1280}");
    }

    private static JsonObject migrate(AetherDataFixer fixer) {
        TaggedDynamic data = new TaggedDynamic(DocsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, new JsonObject()));
        return (JsonObject) fixer.update(data, new DataVersion(1), new DataVersion(2)).value().value();
    }

    @Test
    void anImportAcceptsOnlyValidSettings() throws Exception {
        assertThat(imported("{\"version\":1,\"colorScheme\":\"dark\"}").get("theme").getAsString())
                .isEqualTo("dark");
        for (String bad : List.of("", "[]", "{}", "{\"version\":", "{\"version\":-1}",
                "{\"version\":3}", "{\"version\":\"new\"}", "{\"version\":null}",
                "{\"version\":3000000000}", "[".repeat(100_000),
                "{\"version\":1} {}", " ".repeat(100_001), nested(21))) {
            assertThatThrownBy(() -> imported(bad)).isInstanceOf(IOException.class);
        }
    }

    @Test
    void anImportWithinTheLimitsIsMigrated() throws Exception {
        assertThat(imported(nested(20)).get("version").getAsInt()).isEqualTo(2);
    }

    @Test
    void theParserLimitsApply() throws Exception {
        assertThat(ImportSettings.jackson().readTree("{\"version\":1}").get("version").asInt())
                .isEqualTo(1);
        assertThatThrownBy(() -> ImportSettings.jackson().readTree("[".repeat(21) + "]".repeat(21)))
                .isInstanceOf(IOException.class);
        byte[] large = ("[" + "1,".repeat(60_000) + "1]").getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> ImportSettings.jackson().readTree(large))
                .isInstanceOf(IOException.class);

        Object version = ImportSettings.readYaml("version: 1");
        assertThat(version).hasToString("{version=1}");
        for (String bad : List.of("a: &a [1]\nb: *a", "a: 1\na: 2",
                "a: !!java.net.URL [\"http://localhost\"]", "a: " + "x".repeat(100_001),
                "a: " + "[".repeat(21) + "]".repeat(21))) {
            assertThatThrownBy(() -> ImportSettings.readYaml(bad))
                    .isInstanceOf(YAMLException.class);
        }
        assertThatThrownBy(() -> ImportSettings.readYaml("a: &a dark\nb: *a"))
                .isInstanceOf(IOException.class);
    }

    private static String nested(int levels) {
        return "{\"version\":1,\"a\":" + "[".repeat(levels - 1) + "]".repeat(levels - 1) + "}";
    }

    private JsonObject imported(String upload) throws IOException {
        return ImportSettings.read(rename,
                new ByteArrayInputStream(upload.getBytes(StandardCharsets.UTF_8)));
    }

    private static String file(String name) {
        return DocsFiles.text("howto/operate/" + name);
    }

    private static JsonObject json(String name) {
        return JsonParser.parseString(file(name)).getAsJsonObject();
    }

    private static String text(JsonObject settings) {
        return new GsonBuilder().setPrettyPrinting().create().toJson(settings) + "\n";
    }

    private static final class Corrected implements DataFixerBootstrap {

        private SchemaRegistry schemas;

        @Override
        public void registerSchemas(SchemaRegistry schemas) {
            this.schemas = schemas;
            schemas.register(new SettingsSchema(1, null));
            schemas.register(new SettingsSchema(2, null));
            schemas.register(new SettingsSchema(3, null));
        }

        // @start region="operate-register-correction"
        @Override
        public void registerFixes(FixRegistrar fixes) {
            fixes.register(SETTINGS, new AutoSaveToBoolean(schemas)); // unchanged
            fixes.register(SETTINGS, new AutoSaveOffToBoolean(schemas));
        }
        // @end
    }

    private static final class Undo implements DataFixerBootstrap {

        private SchemaRegistry schemas;

        @Override
        public void registerSchemas(SchemaRegistry schemas) {
            this.schemas = schemas;
            schemas.register(new SettingsSchema(1, null));
            schemas.register(new SettingsSchema(2, null));
            schemas.register(new SettingsSchema(3, null));
        }

        @Override
        public void registerFixes(FixRegistrar fixes) {
            fixes.register(SETTINGS, new RenameTheme<>());
            fixes.register(SETTINGS, new UndoThemeRename(schemas));
        }
    }

    private static final TypeReference SETTINGS = DocsMigrations.SETTINGS;
}
