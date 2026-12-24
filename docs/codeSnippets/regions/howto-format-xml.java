public static String migrate(AetherDataFixer fixer, String text)
        throws IOException {
    JsonNode old = JacksonXmlOps.INSTANCE.mapper().readTree(text);
    TaggedDynamic settings = new TaggedDynamic(
            new TypeReference("settings"),
            new Dynamic<>(JacksonXmlOps.INSTANCE, old));

    TaggedDynamic current = fixer.update(
            settings, new DataVersion(1), new DataVersion(2));
    return JacksonXmlOps.INSTANCE.mapper()
            .writerWithDefaultPrettyPrinter()
            .withRootName("settings")
            .writeValueAsString(current.value().value());
}
