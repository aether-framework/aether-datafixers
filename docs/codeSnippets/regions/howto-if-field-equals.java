public final class ReplaceClassicTheme extends SchemaDataFix {

    public ReplaceClassicTheme(SchemaRegistry schemas) {
        super("replace-classic-theme",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.ifFieldEquals(GsonOps.INSTANCE, "theme", "classic",
                Rules.setField(GsonOps.INSTANCE, "theme",
                        new Dynamic<>(GsonOps.INSTANCE,
                                new JsonPrimitive("light"))));
    }
}
