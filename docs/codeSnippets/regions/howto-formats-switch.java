public static JsonElement load(AetherDataFixer fixer, Path folder)
        throws IOException {
    TaggedDynamic old = new TaggedDynamic(
            new TypeReference("settings"), read(folder));

    TaggedDynamic current = fixer.update(
            old, new DataVersion(1), new DataVersion(2));
    return (JsonElement) current.value().value();
}

private static Dynamic<JsonElement> read(Path folder) throws IOException {
    Path json = folder.resolve("settings.json");
    if (Files.exists(json)) {
        return new Dynamic<>(GsonOps.INSTANCE,
                JsonParser.parseString(Files.readString(json)));
    }
    String text = Files.readString(folder.resolve("settings.yml"));
    Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
    Object loaded = SnakeYamlOps.wrap(yaml.load(text));
    return new Dynamic<>(SnakeYamlOps.INSTANCE, loaded)
            .convert(GsonOps.INSTANCE);
}
