private static DataVersion storedVersion(JsonObject settings) {
    if (!settings.has("version")) {
        return new DataVersion(1); // the first release stored no version
    }
    return new DataVersion(settings.get("version").getAsInt());
}
