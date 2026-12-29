public static void keep(Path file, byte[] content, String suffix)
        throws IOException {
    Path temporary = writeTemporary(file, content);
    String name = file.getFileName() + suffix;
    for (int number = 1; ; number++) {
        Path copy = file.resolveSibling(
                number == 1 ? name : name + "." + number);
        try {
            Files.move(temporary, copy); // fails if the name is taken
            return;
        } catch (FileAlreadyExistsException e) {
            if (Files.mismatch(temporary, copy) == -1) {
                Files.delete(temporary);
                return; // an earlier start kept the same content
            }
        }
    }
}
