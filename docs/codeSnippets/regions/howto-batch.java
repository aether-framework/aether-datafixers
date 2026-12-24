public final class UpdateEditorFields extends SchemaDataFix {

    public UpdateEditorFields(SchemaRegistry schemas) {
        super("update-editor-fields", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.batch(GsonOps.INSTANCE, settings -> settings
                .rename("colorScheme", "theme")
                .rename("font", "fontFamily")
                .remove("telemetryId")
                .addIfMissing("language", current -> current.createString("en")));
    }
}
