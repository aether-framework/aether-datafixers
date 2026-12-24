public static String migrate(AetherDataFixer fixer, String text)
        throws IOException {
    JsonNode old = JacksonJsonOps.INSTANCE.mapper().readTree(text);
    TaggedDynamic settings = new TaggedDynamic(
            new TypeReference("settings"),
            new Dynamic<>(JacksonJsonOps.INSTANCE, old));

    TaggedDynamic current = fixer.update(
            settings, new DataVersion(1), new DataVersion(2));
    return JacksonJsonOps.INSTANCE.mapper()
            .writerWithDefaultPrettyPrinter()
            .writeValueAsString(current.value().value());
}
