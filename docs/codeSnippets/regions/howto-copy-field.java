public final class CopyTheme extends SchemaDataFix {

    public CopyTheme(SchemaRegistry schemas) {
        super("copy-theme", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.copyField(GsonOps.INSTANCE, "theme", "preview.theme");
    }
}
