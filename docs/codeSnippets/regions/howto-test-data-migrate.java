@SuppressWarnings("unchecked")
private Dynamic<JsonElement> migrate(Dynamic<JsonElement> old, int version) {
    TaggedDynamic settings = new TaggedDynamic(SettingsMigrations.SETTINGS, old);
    TaggedDynamic current = fixer.update(
            settings, new DataVersion(version), fixer.currentVersion());
    return (Dynamic<JsonElement>) current.value();
}
