public final class RetiredMigrations implements DataFixerBootstrap {

    public static final TypeReference SETTINGS = new TypeReference("settings");
    public static final DataVersion OLDEST = new DataVersion(2);
    public static final DataVersion CURRENT = new DataVersion(4);

    private SchemaRegistry schemas;

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        this.schemas = schemas;
        Schema version2 = new SettingsSchema(2, null); // the first one left
        Schema version3 = new SettingsSchema(3, version2);
        Schema version4 = new SettingsSchema(4, version3);
        schemas.register(version2);
        schemas.register(version3);
        schemas.register(version4);
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        fixes.register(SETTINGS, new SettingsV2ToV3(schemas));
        fixes.register(SETTINGS, new SettingsV3ToV4(schemas));
    }
}
