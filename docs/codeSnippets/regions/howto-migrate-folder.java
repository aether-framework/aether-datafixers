public static Map<Path, Exception> migrate(AetherDataFixer fixer, Path folder)
        throws IOException {
    List<Path> files;
    try (Stream<Path> entries = Files.list(folder)) {
        files = entries.filter(file -> file.toString().endsWith(".json"))
                .sorted()
                .toList();
    }

    Map<Path, Exception> failures = new TreeMap<>();
    for (Path file : files) {
        try {
            requireSettings(file);
            SettingsStore.load(fixer, file);
        } catch (IOException | RuntimeException e) {
            failures.put(file, e); // go on with the other files
        }
    }
    return failures;
}
