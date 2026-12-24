public final class SettingsFile {

    private static final Gson GSON = new GsonBuilder()
            .serializeNulls().setPrettyPrinting().create();
    private static final AetherDataFixer FIXER = new DataFixerRuntimeFactory()
            .create(SettingsMigrations.CURRENT, new SettingsMigrations());

    private SettingsFile() {
    }
