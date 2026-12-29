static void run(AetherDataFixer fixer, Path folder) throws IOException {
    Map<Path, Exception> failures = MigrateFolder.migrate(fixer, folder);
    failures.forEach((file, failure) -> System.out.println(
            file.getFileName() + ": " + failure.getMessage()));
}
