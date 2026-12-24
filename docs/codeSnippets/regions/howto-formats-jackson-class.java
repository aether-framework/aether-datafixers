public static EditorSettings load(AetherDataFixer fixer, String text)
        throws IOException {
    TaggedDynamic old = new TaggedDynamic(new TypeReference("settings"),
            new Dynamic<>(OPS, MAPPER.readTree(text)));

    TaggedDynamic current = fixer.update(
            old, new DataVersion(1), new DataVersion(2));
    return MAPPER.treeToValue(
            (JsonNode) current.value().value(), EditorSettings.class);
}

public record EditorSettings(String theme, int fontSize) {
}
