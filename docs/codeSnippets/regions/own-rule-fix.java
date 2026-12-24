public final class RenameMailFields extends SchemaDataFix {

    private static final GsonOps OPS = GsonOps.INSTANCE;

    public RenameMailFields(SchemaRegistry schemas) {
        super("rename-mail-fields",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(
            Schema inputSchema, Schema outputSchema) {
        return Rules.seq(
                ListRules.renameInEntries(OPS, "accounts", "mail", "email"),
                ListRules.renameInEntries(OPS, "contacts", "mail", "email"));
    }
}
