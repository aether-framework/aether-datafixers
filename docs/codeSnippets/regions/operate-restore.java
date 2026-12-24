static void restore(Path file, Path copy) throws IOException {
    byte[] old = Files.readAllBytes(copy);
    if (Files.exists(file) && Files.mismatch(file, copy) != -1) {
        SettingsStore.keep(file, Files.readAllBytes(file), ".newer");
    }
    SettingsStore.replace(file, old);
}
