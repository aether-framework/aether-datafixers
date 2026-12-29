public static Settings load(
        AetherDataFixer fixer, JsonElement json, int version) {
    TaggedDynamic old = new TaggedDynamic(
            new TypeReference("settings"),
            new Dynamic<>(GsonOps.INSTANCE, json));
    TaggedDynamic current = fixer.update(
            old, new DataVersion(version), fixer.currentVersion());
    return Settings.CODEC.parse(current.value()).getOrThrow(message ->
            new IllegalArgumentException(
                    "Unreadable settings: " + message));
}
