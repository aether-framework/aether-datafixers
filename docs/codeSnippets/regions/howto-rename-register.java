public final class SettingsMigrations implements DataFixerBootstrap {

    public static final TypeReference SETTINGS =
            new TypeReference("settings");
    public static final DataVersion CURRENT = new DataVersion(2);

    private SchemaRegistry schemas;

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        this.schemas = schemas;
        schemas.register(new SettingsSchema(1, null));
        schemas.register(new SettingsSchema(2, null));
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        fixes.register(SETTINGS, new RenameColorScheme(schemas));
    }
}
