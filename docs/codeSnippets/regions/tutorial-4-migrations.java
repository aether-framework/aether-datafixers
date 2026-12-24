public final class SettingsMigrations implements DataFixerBootstrap {

    public static final TypeReference SETTINGS = new TypeReference("settings");
    public static final DataVersion CURRENT = new DataVersion(4);

    private SchemaRegistry schemas;

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        this.schemas = schemas;
        Schema version1 = new SettingsSchema(1, null);
        Schema version2 = new SettingsSchema(2, version1);
        Schema version3 = new SettingsSchema(3, version2);
        Schema version4 = new SettingsSchema(4, version3);
        schemas.register(version1);
        schemas.register(version2);
        schemas.register(version3);
        schemas.register(version4);
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        fixes.register(SETTINGS, new SettingsV1ToV2());
        fixes.register(SETTINGS, new SettingsV2ToV3(schemas));
        fixes.register(SETTINGS, new SettingsV3ToV4(schemas));
    }
}
