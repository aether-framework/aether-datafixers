public static JsonElement save(AetherDataFixer fixer, Settings settings) {
    TaggedDynamic data = fixer.encode(CURRENT, SETTINGS, settings,
            GsonOps.INSTANCE);
    return (JsonElement) data.value().value();
}
