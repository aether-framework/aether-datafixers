public final class PlainMigrations implements DataFixerBootstrap {

    public static final TypeReference SETTINGS =
            new TypeReference("settings");
    public static final DataVersion CURRENT = new DataVersion(2);

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        // a fix without rules needs no schema
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        fixes.register(SETTINGS, new MergeRecentFiles<JsonElement>());
    }
}
