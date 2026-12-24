static void restore(Path file, int version) throws IOException {
    Path copy = file.resolveSibling(file.getFileName() + ".v" + version);
    Path newer = file.resolveSibling(file.getFileName() + ".newer");
    if (Files.notExists(copy)) {
        throw new IOException("There is no copy of version " + version);
    }
    Files.copy(file, newer, StandardCopyOption.REPLACE_EXISTING);
    Files.copy(copy, file, StandardCopyOption.REPLACE_EXISTING);
}
