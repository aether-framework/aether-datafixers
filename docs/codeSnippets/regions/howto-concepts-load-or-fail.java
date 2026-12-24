static JsonObject load(AetherDataFixer fixer, Path file)
        throws IOException {
    String name = file.getFileName().toString();
    JsonObject json;
    DataVersion stored;
    try {
        json = JsonParser.parseString(Files.readString(file))
                .getAsJsonObject();
        stored = new DataVersion(
                json.has("version") ? json.get("version").getAsInt() : 1);
    } catch (RuntimeException e) {
        throw new IOException("Cannot read " + name + ".", e);
    }
    if (stored.compareTo(fixer.currentVersion()) > 0) {
        throw new IOException(name + " was saved by a newer version.");
    }
    TaggedDynamic settings = new TaggedDynamic(
            SettingsMigrations.SETTINGS,
            new Dynamic<>(GsonOps.INSTANCE, json));
    try {
        JsonObject current = (JsonObject) fixer
                .update(settings, stored, fixer.currentVersion())
                .value().value();
        current.addProperty("version", fixer.currentVersion().getVersion());
        return current;
    } catch (FixException e) {
        throw new IOException("Cannot update " + name
                + ". The file was not changed.", e);
    }
}
