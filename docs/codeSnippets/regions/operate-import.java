private static final int MAX_BYTES = 1_000_000;

static JsonObject read(AetherDataFixer fixer, InputStream upload)
        throws IOException {
    byte[] bytes = upload.readNBytes(MAX_BYTES + 1);
    if (bytes.length > MAX_BYTES) {
        throw new IOException("The file is too large.");
    }

    try {
        String json = new String(bytes, StandardCharsets.UTF_8);
        JsonObject settings = JsonParser.parseString(json).getAsJsonObject();
        int version = settings.get("version").getAsInt();
        if (version < 1 || version > fixer.currentVersion().getVersion()) {
            throw new IOException("Unknown settings version " + version);
        }
        return StoredVersion.migrate(fixer, settings);
    } catch (RuntimeException e) {
        throw new IOException("The file holds no valid settings.", e);
    }
}
