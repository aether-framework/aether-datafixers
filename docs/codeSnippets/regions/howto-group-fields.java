public final class GroupWindowFields extends SchemaDataFix {

    public GroupWindowFields(SchemaRegistry schemas) {
        super("group-window-fields",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.groupFields(GsonOps.INSTANCE, "window", "width", "height");
    }
}
