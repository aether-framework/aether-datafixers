static Map<String, Integer> countVersions(Path folder) throws IOException {
    List<Path> files;
    try (Stream<Path> entries = Files.list(folder)) {
        files = entries.filter(file -> file.toString().endsWith(".json"))
                .toList();
    }

    Map<String, Integer> count = new TreeMap<>();
    for (Path file : files) {
        count.merge(versionOf(file), 1, Integer::sum);
    }
    return count;
}

private static String versionOf(Path file) {
    try {
        JsonObject settings = JsonParser.parseString(
                Files.readString(file)).getAsJsonObject();
        return settings.has("version")
                ? "version " + settings.get("version").getAsInt()
                : "no version";
    } catch (IOException | RuntimeException e) {
        return "unreadable";
    }
}
