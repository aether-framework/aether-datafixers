public static JsonObject load(AetherDataFixer fixer, Path file)
        throws IOException {
    JsonObject settings = JsonParser.parseString(Files.readString(file))
            .getAsJsonObject();
    DataVersion stored = storedVersion(settings);
    DataVersion current = fixer.currentVersion();
    if (stored.compareTo(current) > 0) {
        throw new IOException("Settings of version " + stored.getVersion()
                + " need a newer release of the editor.");
    }
    if (settings.has("version") && stored.equals(current)) {
        return settings; // nothing to do, nothing to write
    }

    TaggedDynamic old = new TaggedDynamic(
            SETTINGS, new Dynamic<>(GsonOps.INSTANCE, settings));
    TaggedDynamic updated = fixer.update(old, stored, current);
    JsonObject migrated = (JsonObject) updated.value().value();
    migrated.addProperty("version", current.getVersion());

    String copy = file.getFileName() + ".v" + stored.getVersion();
    Files.copy(file, file.resolveSibling(copy),
            StandardCopyOption.REPLACE_EXISTING);
    save(file, migrated);
    return migrated;
}
