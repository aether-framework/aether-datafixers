static JsonObject toVersion1(JsonObject document, int dataVersion)
        throws IOException {
    if (dataVersion == 1) {
        return document;
    }
    if (dataVersion != 2) {
        throw new IOException("Unknown data version " + dataVersion);
    }

    JsonObject older = document.deepCopy();
    if (older.has("theme")) {
        older.add("colorScheme", older.remove("theme"));
    }
    return older;
}
