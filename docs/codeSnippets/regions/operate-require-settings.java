private static final Set<String> NAMES =
        Set.of("colorScheme", "theme", "fontSize");

private static void requireSettings(Path file) throws IOException {
    JsonObject content = JsonParser.parseString(Files.readString(file))
            .getAsJsonObject();
    if (NAMES.stream().noneMatch(content::has)) {
        throw new IOException("No known setting, the file is not changed.");
    }
}
