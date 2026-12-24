public final class AddLineHeight extends SchemaDataFix {

    public AddLineHeight(SchemaRegistry schemas) {
        super("add-line-height",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.ifFieldMissing(GsonOps.INSTANCE, "lineHeight",
                settings -> addLineHeight(settings));
    }

    private static <T> Dynamic<T> addLineHeight(Dynamic<T> settings) {
        return settings.getOptional("fontSize")
                .flatMap(fontSize -> fontSize.asInt().result())
                .map(size -> settings.set("lineHeight",
                        settings.createInt(size * 3 / 2)))
                .orElse(settings); // no usable font size
    }
}
