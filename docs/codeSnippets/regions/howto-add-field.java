public final class AddLanguage extends SchemaDataFix {

    public AddLanguage(SchemaRegistry schemas) {
        super("add-language", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.addField(GsonOps.INSTANCE, "language",
                new Dynamic<>(GsonOps.INSTANCE, new JsonPrimitive("en")));
    }
}
