public static JsonObject load(Path file) throws IOException {
    JsonObject settings;
    DataVersion stored;
    try {
        settings = JsonParser.parseString(Files.readString(file))
                .getAsJsonObject();
        stored = storedVersion(settings);
    } catch (RuntimeException e) {
        throw new IOException("Cannot read the settings in " + file, e);
    }
    if (stored.compareTo(FIXER.currentVersion()) > 0) {
        throw new IOException(
                "The settings were saved by a newer version of the editor: "
                + stored.getVersion());
    }

    TaggedDynamic old = new TaggedDynamic(
            SettingsMigrations.SETTINGS,
            new Dynamic<>(GsonOps.INSTANCE, settings));
    TaggedDynamic current = FIXER.update(old, stored, FIXER.currentVersion());

    JsonObject migrated = (JsonObject) current.value().value();
    migrated.addProperty("version", FIXER.currentVersion().getVersion());
    return migrated;
}
