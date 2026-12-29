static List<JsonObject> migrateAll(AetherDataFixer fixer,
                                   List<JsonObject> documents) {
    return documents.parallelStream()
            .map(document -> StoredVersion.migrate(fixer, document))
            .toList();
}
