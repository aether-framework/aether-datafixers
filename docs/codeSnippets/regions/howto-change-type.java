public final class FontSizeToNumber extends SchemaDataFix {

    public FontSizeToNumber(SchemaRegistry schemas) {
        super("font-size-to-number",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.transformField(GsonOps.INSTANCE, "fontSize",
                FontSizeToNumber::toNumber);
    }

    private static Dynamic<?> toNumber(Dynamic<?> fontSize) {
        String text = fontSize.asString().result().orElse("");
        return text.matches("[0-9]{1,3}")
                ? fontSize.createInt(Integer.parseInt(text))
                : fontSize; // an unexpected value stays as it is
    }
}
