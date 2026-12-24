static JsonObject load(AetherDataFixer fixer, Path file)
        throws IOException {
    JsonObject json = JsonParser.parseString(Files.readString(file))
            .getAsJsonObject();
    TaggedDynamic settings = new TaggedDynamic(
            SettingsMigrations.SETTINGS,
            new Dynamic<>(GsonOps.INSTANCE, json));
    DataVersion stored = new DataVersion(json.get("version").getAsInt());
    try {
        JsonObject current = (JsonObject) fixer
                .update(settings, stored, fixer.currentVersion())
                .value().value();
        current.addProperty("version", fixer.currentVersion().getVersion());
        return current;
    } catch (FixException e) {
        throw new IOException("Cannot update " + file.getFileName()
                + ". The file was not changed.", e);
    }
}
