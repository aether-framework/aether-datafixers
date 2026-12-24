private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls() // otherwise Gson leaves out fields that are null
        .create();

static void save(Path file, JsonObject settings) throws IOException {
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    Files.writeString(temporary, GSON.toJson(settings));
    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
}
