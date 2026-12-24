static JsonElement migrate(AetherDataFixer fixer, JsonElement json,
                           int storedVersion) {
    Dynamic<JsonElement> data = new Dynamic<>(GsonOps.INSTANCE, json);
    TaggedDynamic settings =
            new TaggedDynamic(SettingsMigrations.SETTINGS, data);

    TaggedDynamic current = fixer.update(settings,
            new DataVersion(storedVersion), fixer.currentVersion());
    return (JsonElement) current.value().value();
}
