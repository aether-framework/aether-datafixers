static DataVersion storedVersion(JsonObject settings) {
    if (settings.has("version")) {
        return new DataVersion(settings.get("version").getAsInt());
    }
    // Files without a version: only version 1 had the field "colorScheme".
    return new DataVersion(settings.has("colorScheme") ? 1 : 2);
}
