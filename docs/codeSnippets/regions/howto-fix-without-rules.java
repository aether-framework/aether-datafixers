public final class RenameTheme<T> implements DataFix<T> {

    @Override
    public String name() {
        return "rename-theme";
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
    public Dynamic<T> apply(TypeReference type, Dynamic<T> settings,
                            DataFixerContext context) {
        Dynamic<T> theme = settings.get("colorScheme");
        if (theme == null) {
            return settings;
        }
        return settings.remove("colorScheme").set("theme", theme);
    }
}
