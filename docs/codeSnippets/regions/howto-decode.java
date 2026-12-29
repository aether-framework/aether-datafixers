public static Settings load(AetherDataFixer fixer, JsonElement json) {
    TaggedDynamic old = new TaggedDynamic(
            SETTINGS, new Dynamic<>(GsonOps.INSTANCE, json));
    TaggedDynamic current = fixer.update(old, new DataVersion(1), CURRENT);
    return fixer.decode(CURRENT, current);
}
