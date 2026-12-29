@Test
void unexpectedAutoSaveValueIsKept() throws Exception {
    JsonObject loaded = SettingsFile.load(resource("settings-unexpected.json"));

    assertEquals("sometimes", loaded.get("autoSave").getAsString());
}
