class OldSettingsTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void everyOldFileLoads(int version) throws Exception {
        JsonObject loaded = SettingsFile.load(
                resource("settings-v" + version + ".json"));

        String expected = Files.readString(
                resource("settings-v" + version + "-loaded.json"));
        assertEquals(JsonParser.parseString(expected), loaded);
    }
