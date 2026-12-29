public static String migrateFile(AetherDataFixer fixer, String text)
        throws IOException {
    JacksonJsonOps ops = JacksonJsonOps.INSTANCE;
    JsonNode old = ops.mapper().readTree(text);
    DataVersion stored = new DataVersion(
            Integer.parseInt(old.path("version").asText()));
    DataVersion current = fixer.currentVersion();

    TaggedDynamic updated = fixer.update(
            new TaggedDynamic(new TypeReference("settings"),
                    new Dynamic<>(ops, old)),
            stored, current);
    ObjectNode migrated = (ObjectNode) updated.value().value();
    migrated.put("version", current.getVersion());
    return ops.mapper().writerWithDefaultPrettyPrinter()
            .writeValueAsString(migrated);
}
