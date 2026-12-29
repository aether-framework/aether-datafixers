public static JsonObject save(AetherDataFixer fixer, Settings settings) {
    JsonObject json = Settings.CODEC
            .encodeStart(GsonOps.INSTANCE, settings)
            .getOrThrow(IllegalStateException::new)
            .getAsJsonObject();
    json.addProperty("version", fixer.currentVersion().getVersion());
    return json;
}
