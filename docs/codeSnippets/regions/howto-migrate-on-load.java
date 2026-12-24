public static JsonObject load(AetherDataFixer fixer, Path file) throws IOException {
    JsonObject settings = JsonParser.parseString(Files.readString(file))
            .getAsJsonObject();
    DataVersion stored = storedVersion(settings);
    if (stored.equals(fixer.currentVersion())) {
        return settings;
    }

    TaggedDynamic old = new TaggedDynamic(
            SETTINGS, new Dynamic<>(GsonOps.INSTANCE, settings));
    TaggedDynamic current = fixer.update(old, stored, fixer.currentVersion());
    JsonObject migrated = (JsonObject) current.value().value();
    migrated.addProperty("version", fixer.currentVersion().getVersion());

    Files.copy(file, file.resolveSibling(file.getFileName() + ".v" + stored.getVersion()),
            StandardCopyOption.REPLACE_EXISTING);
    save(file, migrated);
    return migrated;
}
