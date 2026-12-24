public final class SettingsV1ToV2 implements DataFix<JsonElement> {

    @Override
    public String name() {
        return "settings-v1-to-v2";
    }

    @Override
    public DataVersion fromVersion() {
        return new DataVersion(1);
    }

    @Override
    public DataVersion toVersion() {
        return new DataVersion(2);
    }

    @Override
    public Dynamic<JsonElement> apply(
            TypeReference type, Dynamic<JsonElement> settings,
            DataFixerContext context) {
        Dynamic<JsonElement> theme = settings.get("colorScheme");
        return theme == null
                ? settings
                : settings.remove("colorScheme").set("theme", theme);
    }
}
