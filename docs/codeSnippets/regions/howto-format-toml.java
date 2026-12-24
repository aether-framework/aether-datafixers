public static String migrate(AetherDataFixer fixer, String text)
        throws IOException {
    JsonNode old = JacksonTomlOps.INSTANCE.mapper().readTree(text);
    TaggedDynamic settings = new TaggedDynamic(
            new TypeReference("settings"),
            new Dynamic<>(JacksonTomlOps.INSTANCE, old));

    TaggedDynamic current = fixer.update(
            settings, new DataVersion(1), new DataVersion(2));
    return JacksonTomlOps.INSTANCE.mapper()
            .writeValueAsString(current.value().value());
}
