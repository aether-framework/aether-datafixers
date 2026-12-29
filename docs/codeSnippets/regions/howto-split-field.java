public final class SplitFont extends SchemaDataFix {

    private static final Pattern FONT = Pattern.compile("(.+) ([0-9]{1,3})");

    public SplitFont(SchemaRegistry schemas) {
        super("split-font", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.dynamicTransform("split font", GsonOps.INSTANCE,
                settings -> splitFont(settings));
    }

    private static <T> Dynamic<T> splitFont(Dynamic<T> settings) {
        String font = settings.getOptional("font")
                .flatMap(value -> value.asString().result())
                .orElse("");
        Matcher parts = FONT.matcher(font);
        if (!parts.matches()) {
            return settings; // missing or unexpected: leave it alone
        }
        return settings.remove("font")
                .set("fontFamily", settings.createString(parts.group(1)))
                .set("fontSize",
                        settings.createInt(Integer.parseInt(parts.group(2))));
    }
}
