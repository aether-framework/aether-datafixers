public final class AddHashToColors extends SchemaDataFix {

    private static final GsonOps OPS = GsonOps.INSTANCE;

    public AddHashToColors(SchemaRegistry schemas) {
        super("add-hash-to-colors",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(
            Schema inputSchema, Schema outputSchema) {
        return Rules.seq(
                ColorRules.addHash(OPS, "background"),
                ColorRules.addHash(OPS, "textColor"),
                ColorRules.addHash(OPS, "selection"));
    }
}
