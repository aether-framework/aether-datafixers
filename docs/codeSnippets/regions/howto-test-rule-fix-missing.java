@Test
void keepsSettingsWithoutAColorScheme() {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("fontSize", 14)
            .build();

    MigrationTester.<JsonElement>forFixer(fixer())
            .forType(SettingsMigrations.SETTINGS)
            .withInput(old)
            .from(1)
            .to(2)
            .expectOutput(old)
            .verify();
}
