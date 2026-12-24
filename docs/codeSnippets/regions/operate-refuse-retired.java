static void requireSupported(DataVersion stored) throws IOException {
    if (stored.compareTo(RetiredMigrations.OLDEST) < 0) {
        throw new IOException("Settings of version " + stored.getVersion()
                + " are too old. Open and save them once with editor 1.4.");
    }
}
