public static void save(Path file, JsonObject settings) throws IOException {
    Files.writeString(file, GSON.toJson(settings) + "\n");
}
