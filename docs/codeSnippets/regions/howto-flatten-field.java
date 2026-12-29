public final class FlattenWindow extends SchemaDataFix {

    public FlattenWindow(SchemaRegistry schemas) {
        super("flatten-window",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.flattenField(GsonOps.INSTANCE, "window");
    }
}
