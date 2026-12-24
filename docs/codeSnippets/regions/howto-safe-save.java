static void save(Path file, JsonObject settings) throws IOException {
    Path directory = file.toAbsolutePath().getParent();
    Path temporary = Files.createTempFile(directory, "settings", ".tmp");
    Files.writeString(temporary, settings.toString());
    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
}
