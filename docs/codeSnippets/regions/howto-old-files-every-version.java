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
