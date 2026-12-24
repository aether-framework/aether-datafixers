@ParameterizedTest
@MethodSource("savedFiles")
void aSecondLoadChangesNothing(String name, @TempDir Path folder)
        throws IOException {
    JsonObject first = SettingsFile.load(FILES.resolve("saved").resolve(name));

    Path file = folder.resolve("settings.json");
    SettingsFile.save(file, first);
    assertEquals(first, SettingsFile.load(file));
}
