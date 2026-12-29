public static JsonObject migrate(AetherDataFixer fixer, JsonObject settings) {
    DataVersion stored =
            new DataVersion(settings.get("version").getAsInt());
    DataVersion current = fixer.currentVersion();

    TaggedDynamic old = new TaggedDynamic(
            SETTINGS, new Dynamic<>(GsonOps.INSTANCE, settings));
    TaggedDynamic updated = fixer.update(old, stored, current);

    JsonObject migrated = (JsonObject) updated.value().value();
    migrated.addProperty("version", current.getVersion());
    return migrated;
}
