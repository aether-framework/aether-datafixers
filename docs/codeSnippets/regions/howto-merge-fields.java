public final class MergeAuthorName extends SchemaDataFix {

    public MergeAuthorName(SchemaRegistry schemas) {
        super("merge-author-name",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.dynamicTransform("merge author name", GsonOps.INSTANCE,
                settings -> mergeName(settings));
    }

    private static <T> Dynamic<T> mergeName(Dynamic<T> settings) {
        Optional<String> first = text(settings, "firstName");
        Optional<String> last = text(settings, "lastName");
        if (first.isEmpty() || last.isEmpty()) {
            return settings; // a part is missing: keep what is there
        }
        return settings.remove("firstName").remove("lastName")
                .set("author",
                        settings.createString(first.get() + " " + last.get()));
    }

    private static <T> Optional<String> text(Dynamic<T> settings,
            String field) {
        return settings.getOptional(field)
                .flatMap(value -> value.asString().result());
    }
}
