static DataVersion storedVersion(JsonObject settings) {
    if (settings.has("version")) {
        return new DataVersion(settings.get("version").getAsInt());
    }
    // No version stored: only version 2 uses the name "theme".
    return new DataVersion(settings.has("theme") ? 2 : 1);
}
