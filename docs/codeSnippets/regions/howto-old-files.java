class OldSettingsFilesTest {

    private static final Path FILES =
            Path.of("src/test/resources/docs/howto/old-settings");

    @ParameterizedTest
    @MethodSource("savedFiles")
    void loadsAsExpected(String name) throws IOException {
        JsonObject loaded = SettingsFile.load(FILES.resolve("saved").resolve(name));

        String expected = Files.readString(
                FILES.resolve("expected").resolve(name));
        assertEquals(JsonParser.parseString(expected), loaded);
    }

    static List<String> savedFiles() throws IOException {
        try (Stream<Path> files = Files.list(FILES.resolve("saved"))) {
            return files.map(file -> file.getFileName().toString())
                    .sorted()
                    .toList();
        }
    }
