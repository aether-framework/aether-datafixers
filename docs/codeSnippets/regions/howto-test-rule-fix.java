@Test
void renamesTheColorScheme() {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("colorScheme", "dark")
            .put("fontSize", 14)
            .build();
    Dynamic<JsonElement> expected = TestData.gson().object()
            .put("theme", "dark")
            .put("fontSize", 14)
            .build();

    MigrationTester.<JsonElement>forFixer(fixer())
            .forType(SettingsMigrations.SETTINGS)
            .withInput(old)
            .from(1)
            .to(2)
            .expectOutput(expected)
            .verify();
}
