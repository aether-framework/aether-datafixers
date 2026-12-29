public final class MoveFontSize extends SchemaDataFix {

    public MoveFontSize(SchemaRegistry schemas) {
        super("move-font-size",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.moveField(GsonOps.INSTANCE, "fontSize",
                "editor.font.size");
    }
}
