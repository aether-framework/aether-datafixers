private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls() // otherwise Gson leaves out fields that are null
        .create();

public static void save(Path file, JsonObject settings)
        throws IOException {
    replace(file, GSON.toJson(settings).getBytes(StandardCharsets.UTF_8));
}

public static void replace(Path file, byte[] content) throws IOException {
    Path temporary = writeTemporary(file, content);
    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
}

private static Path writeTemporary(Path file, byte[] content)
        throws IOException {
    Path temporary = Files.createTempFile(
            file.toAbsolutePath().getParent(),
            file.getFileName().toString(), ".tmp");
    Files.write(temporary, content);
    try (FileChannel channel = FileChannel.open(
            temporary, StandardOpenOption.WRITE)) {
        channel.force(true); // wait until the disk has the bytes
    }
    return temporary;
}
