import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OldSettingsFilesTest {

    private static final Path FILES =
            Path.of("src/test/resources/docs/howto/old-settings");

    @ParameterizedTest
    @MethodSource("savedFiles")
    void loadsAndSavesAsExpected(String name, @TempDir Path folder)
            throws IOException {
        JsonElement expected = json(FILES.resolve("expected").resolve(name));
        Path file = folder.resolve("settings.json");
        Files.copy(FILES.resolve("saved").resolve(name), file);

        SettingsFile.save(file, SettingsFile.load(file));
        assertEquals(expected, json(file), "after the first load");

        SettingsFile.save(file, SettingsFile.load(file));
        assertEquals(expected, json(file), "after the second load");
    }

    @Test
    void everyVersionHasASavedFile() throws IOException {
        List<String> names = savedFiles();
        int current = SettingsMigrations.CURRENT.getVersion();
        for (int version = 1; version <= current; version++) {
            String prefix = "v" + version + "-";
            assertTrue(names.stream().anyMatch(name -> name.startsWith(prefix)),
                    "No saved file of version " + version);
        }
    }

    static List<String> savedFiles() throws IOException {
        try (Stream<Path> files = Files.list(FILES.resolve("saved"))) {
            return files.map(file -> file.getFileName().toString())
                    .sorted()
                    .toList();
        }
    }

    private static JsonElement json(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file));
    }
}
