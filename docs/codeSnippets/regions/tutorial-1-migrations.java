public final class SettingsMigrations implements DataFixerBootstrap {

    public static final TypeReference SETTINGS = new TypeReference("settings");
    public static final DataVersion CURRENT = new DataVersion(2);

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        // A fix that implements DataFix needs no schema.
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        fixes.register(SETTINGS, new SettingsV1ToV2());
    }
}
