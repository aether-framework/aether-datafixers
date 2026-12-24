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

package de.splatgames.aether.datafixers.examples.docs.howto;

import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import de.splatgames.aether.datafixers.api.DataVersion;
import de.splatgames.aether.datafixers.core.AetherDataFixer;
import de.splatgames.aether.datafixers.examples.docs.support.DocsFiles;
import de.splatgames.aether.datafixers.examples.docs.support.DocsMigrations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StoreSamplesTest {

    private final AetherDataFixer fixer = DocsMigrations.fixer(schemas -> new RenameTheme<>());

    @TempDir
    private Path directory;

    @Test
    void migratesOnceAndKeepsACopy() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        String before = DocsFiles.text("howto/load-before.json");
        String after = DocsFiles.text("howto/load-after.json").trim();

        SettingsStore.load(fixer, file);

        assertThat(Files.readString(file)).isEqualTo(after);
        assertThat(Files.readString(directory.resolve("settings.json.v1"))).isEqualTo(before);

        SettingsStore.load(fixer, file);
        assertThat(Files.readString(file)).isEqualTo(after);
        assertThat(directory.resolve("settings.json.v2")).doesNotExist();
    }

    @Test
    void anExistingCopyIsNeverReplaced() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        String real = Files.readString(file);
        SettingsStore.load(fixer, file);

        String defaults = "{\"colorScheme\":\"light\"}"; // saved by an old release
        Files.writeString(file, defaults);
        SettingsStore.load(fixer, file);

        assertThat(directory.resolve("settings.json.v1")).hasContent(real);
        assertThat(directory.resolve("settings.json.v1.2")).hasContent(defaults);

        Files.writeString(file, real); // the same content again needs no third copy
        SettingsStore.load(fixer, file);
        assertThat(names()).containsExactly(
                "settings.json", "settings.json.v1", "settings.json.v1.2");
    }

    @Test
    void halfACopyDoesNotStopTheNextStart() throws Exception {
        Path file = DocsFiles.copy("howto/load-before.json", directory);
        byte[] old = Files.readAllBytes(file);
        byte[] half = {'{', '"', (byte) 0xC3}; // ends in the middle of a character
        Files.write(directory.resolve("settings.json.v1"), half);
        Files.write(directory.resolve("settings.json123.tmp"), half);

        SettingsStore.load(fixer, file);

        assertThat(Files.readString(file)).contains("\"version\": 2");
        assertThat(directory.resolve("settings.json.v1")).hasBinaryContent(half);
        assertThat(directory.resolve("settings.json.v1.2")).hasBinaryContent(old);
    }

    @Test
    void twoLoadsAtOnceKeepTheOldFile() throws Exception {
        String old = "{\"colorScheme\":\"dark\",\"note\":\"" + "x".repeat(100_000) + "\"}";
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 100; round++) {
                Path folder = Files.createDirectory(directory.resolve("round" + round));
                Path file = Files.writeString(folder.resolve("settings.json"), old);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<?>> loads = Stream.of(1, 2).<Future<?>>map(i -> threads.submit(() -> {
                    start.await();
                    return SettingsStore.load(fixer, file);
                })).toList();
                start.countDown();
                for (Future<?> load : loads) {
                    load.get();
                }

                assertThat(folder.resolve("settings.json.v1")).hasContent(old);
                assertThat(Files.readString(file)).contains("\"version\": 2");
                try (Stream<Path> files = Files.list(folder)) {
                    assertThat(files).hasSize(2);
                }
            }
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void aFileThatCannotBeReadStaysAsItIs() throws Exception {
        assertUnreadable("{\"colorScheme\":", JsonParseException.class);
        assertUnreadable("", IllegalStateException.class);
        assertUnreadable("[]", IllegalStateException.class);
        assertUnreadable("{\"version\":\"new\"}", NumberFormatException.class);
        assertUnreadable("{\"version\":null}", RuntimeException.class);

        byte[] latin1 = "{\"theme\":\"gr\u00fcn\"}".getBytes(StandardCharsets.ISO_8859_1);
        Path file = Files.write(directory.resolve("settings.json"), latin1);
        assertThatThrownBy(() -> SettingsStore.load(fixer, file))
                .isInstanceOf(MalformedInputException.class)
                .isInstanceOf(IOException.class);
        assertThat(file).hasBinaryContent(latin1);
        assertThat(names()).containsExactly("settings.json");
    }

    @Test
    void foreignFilesAreReportedAndNotChanged() throws Exception {
        Path foreign = Files.writeString(directory.resolve("tsconfig.json"),
                "{\"compilerOptions\":{}}");
        Path good = DocsFiles.copy("howto/load-before.json", directory);

        Map<Path, Exception> failures = MigrateFolder.migrate(fixer, directory);

        assertThat(failures).containsOnlyKeys(foreign);
        assertThat(foreign).hasContent("{\"compilerOptions\":{}}");
        assertThat(Files.readString(good)).contains("\"version\": 2");
        assertThat(names()).containsExactly(
                "settings.json", "settings.json.v1", "tsconfig.json");
    }

    @Test
    void detectsTheVersionOfAFileThatStoresNone() {
        assertThat(version("{\"colorScheme\":\"dark\"}")).isEqualTo(new DataVersion(1));
        assertThat(version("{\"theme\":\"dark\"}")).isEqualTo(new DataVersion(2));
        assertThat(version("{\"version\":7}")).isEqualTo(new DataVersion(7));
    }

    @Test
    void aBrokenFileDoesNotStopTheOthers() throws Exception {
        Path broken = Files.writeString(directory.resolve("ada.json"), "{\"colorScheme\":");
        Path good = DocsFiles.copy("howto/load-before.json", directory);

        Map<Path, Exception> failures = MigrateFolder.migrate(fixer, directory);

        assertThat(failures).containsOnlyKeys(broken);
        assertThat(Files.readString(broken)).isEqualTo("{\"colorScheme\":");
        assertThat(Files.readString(good)).contains("\"version\": 2");
    }

    private void assertUnreadable(String content, Class<? extends Exception> type)
            throws Exception {
        Path file = Files.writeString(directory.resolve("settings.json"), content);
        assertThatThrownBy(() -> SettingsStore.load(fixer, file)).isInstanceOf(type);
        assertThat(file).hasContent(content);
    }

    private List<String> names() throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static DataVersion version(String json) {
        return SettingsStore.storedVersion(JsonParser.parseString(json).getAsJsonObject());
    }
}
