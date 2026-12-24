public static JsonObject load(AetherDataFixer fixer, Path folder)
        throws IOException {
    Dynamic<JsonElement> settings = read(folder);
    DataVersion stored = new DataVersion(settings.value()
            .getAsJsonObject().get("version").getAsInt());
    DataVersion current = fixer.currentVersion();

    TaggedDynamic updated = fixer.update(new TaggedDynamic(
            new TypeReference("settings"), settings), stored, current);
    JsonObject migrated = (JsonObject) updated.value().value();
    migrated.addProperty("version", current.getVersion());
    return migrated;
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
