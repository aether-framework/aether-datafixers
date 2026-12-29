static void printMigrated(String json) {
    JsonElement old = JsonParser.parseString(json);
    TaggedDynamic settings = new TaggedDynamic(
            SettingsMigrations.SETTINGS,
            new Dynamic<>(GsonOps.INSTANCE, old));

    AetherDataFixer fixer = new DataFixerRuntimeFactory().create(
            SettingsMigrations.CURRENT, new SettingsMigrations());
    TaggedDynamic current = fixer.update(
            settings, new DataVersion(1), fixer.currentVersion());

    System.out.println(current.value().value());
}
