public final class RenameColorScheme extends SchemaDataFix {

    public RenameColorScheme(SchemaRegistry schemas) {
        super("rename-color-scheme", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme");
    }
}
