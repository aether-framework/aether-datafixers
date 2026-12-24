static Map<String, Integer> countVersions(Path folder) throws IOException {
    List<Path> files;
    try (Stream<Path> entries = Files.list(folder)) {
        files = entries.filter(file -> file.toString().endsWith(".json"))
                .toList();
    }

    Map<String, Integer> count = new TreeMap<>();
    for (Path file : files) {
        count.merge(versionOf(Files.readString(file)), 1, Integer::sum);
    }
    return count;
}

private static String versionOf(String json) {
    try {
        JsonObject settings = JsonParser.parseString(json).getAsJsonObject();
        return settings.has("version")
                ? "version " + settings.get("version").getAsInt()
                : "no version";
    } catch (RuntimeException e) {
        return "unreadable";
    }
}
