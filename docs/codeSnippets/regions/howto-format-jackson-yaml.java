public static String migrate(AetherDataFixer fixer, String text)
        throws IOException {
    JsonNode old = JacksonYamlOps.INSTANCE.mapper().readTree(text);
    TaggedDynamic settings = new TaggedDynamic(
            new TypeReference("settings"),
            new Dynamic<>(JacksonYamlOps.INSTANCE, old));

    TaggedDynamic current = fixer.update(
            settings, new DataVersion(1), new DataVersion(2));
    return JacksonYamlOps.INSTANCE.mapper()
            .writeValueAsString(current.value().value());
}
