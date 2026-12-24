public final class EditorMigrations implements DataFixerBootstrap {

    @Override
    public void registerSchemas(SchemaRegistry schemas) {
        schemas.register(new EditorSchemaV1());
        schemas.register(new EditorSchemaV2());
    }

    @Override
    public void registerFixes(FixRegistrar fixes) {
        // No fix from version 1 to 2 yet.
    }
}
