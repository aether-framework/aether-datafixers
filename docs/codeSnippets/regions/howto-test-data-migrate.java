private static Dynamic<JsonElement> migrate(
        Dynamic<JsonElement> old, int version) {
    return MigrationTester.<JsonElement>forFixer(fixer())
            .forType(SettingsMigrations.SETTINGS)
            .withInput(old)
            .from(version)
            .to(SettingsMigrations.CURRENT)
            .migrate();
}
