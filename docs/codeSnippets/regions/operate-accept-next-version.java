static JsonObject toVersion1(JsonObject document) throws IOException {
    int version = document.get("version").getAsInt();
    if (version == 1) {
        return document;
    }
    if (version != 2) {
        throw new IOException("Unknown document version " + version);
    }

    JsonObject older = document.deepCopy();
    if (older.has("theme")) {
        older.add("colorScheme", older.remove("theme"));
    }
    older.addProperty("version", 1);
    return older;
}
