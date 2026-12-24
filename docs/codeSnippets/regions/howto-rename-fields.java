public final class RenameEditorFields extends SchemaDataFix {

    public RenameEditorFields(SchemaRegistry schemas) {
        super("rename-editor-fields", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        Map<String, String> names = new LinkedHashMap<>();
        names.put("colorScheme", "theme");
        names.put("font", "fontFamily");
        return Rules.renameFields(GsonOps.INSTANCE, names);
    }
}
