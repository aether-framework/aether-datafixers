public final class LimitFontSize extends SchemaDataFix {

    private static final int MAX_SIZE = 72;

    public LimitFontSize(SchemaRegistry schemas) {
        super("limit-font-size",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.conditionalTransform(GsonOps.INSTANCE,
                LimitFontSize::isTooLarge,
                settings -> settings.set("fontSize",
                        settings.createInt(MAX_SIZE)));
    }

    private static boolean isTooLarge(Dynamic<JsonElement> settings) {
        return settings.getOptional("fontSize")
                .flatMap(fontSize -> fontSize.asInt().result())
                .filter(size -> size > MAX_SIZE)
                .isPresent();
    }
}
