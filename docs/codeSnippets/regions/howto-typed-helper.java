public final class TrimAuthor extends SchemaDataFix {

    public TrimAuthor(SchemaRegistry schemas) {
        super("trim-author", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.dynamicTransform("trim author", GsonOps.INSTANCE,
                settings -> trimAuthor(settings));
    }

    private static <T> Dynamic<T> trimAuthor(Dynamic<T> settings) {
        return settings.update("author", author -> author.asString()
                .map(name -> author.createString(name.trim()))
                .result()
                .orElse(author)); // not text: leave it alone
    }
}
