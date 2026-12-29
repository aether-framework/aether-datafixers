private static final int MAX_BYTES = 100_000;
private static final int MAX_DEPTH = 20;

static JsonObject read(AetherDataFixer fixer, InputStream upload)
        throws IOException {
    byte[] bytes = upload.readNBytes(MAX_BYTES + 1);
    if (bytes.length > MAX_BYTES) {
        throw new IOException("The file is too large.");
    }

    try {
        String json = new String(bytes, StandardCharsets.UTF_8);
        JsonReader reader = new JsonReader(new StringReader(json));
        reader.setNestingLimit(MAX_DEPTH);
        JsonObject settings = JsonParser.parseReader(reader).getAsJsonObject();
        if (reader.peek() != JsonToken.END_DOCUMENT) {
            throw new IOException("There is text after the settings.");
        }
        int version = settings.get("version").getAsInt();
        if (version < 1 || version > fixer.currentVersion().getVersion()) {
            throw new IOException("Unknown settings version " + version);
        }
        return StoredVersion.migrate(fixer, settings);
    } catch (RuntimeException e) {
        throw new IOException("The file holds no valid settings.", e);
    }
}
