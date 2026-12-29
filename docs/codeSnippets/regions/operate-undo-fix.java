public final class UndoThemeRename extends SchemaDataFix {

    public UndoThemeRename(SchemaRegistry schemas) {
        super("undo-theme-rename",
                new DataVersion(2), new DataVersion(3), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(
            Schema inputSchema, Schema outputSchema) {
        return Rules.renameField(GsonOps.INSTANCE, "theme", "colorScheme");
    }
}
