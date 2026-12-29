public final class ZoomToFactor extends SchemaDataFix {

    public ZoomToFactor(SchemaRegistry schemas) {
        super("zoom-to-factor",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.transformField(GsonOps.INSTANCE, "zoom",
                ZoomToFactor::toFactor);
    }

    private static Dynamic<?> toFactor(Dynamic<?> zoom) {
        Optional<Double> percent = zoom.asDouble().result();
        return percent.isPresent()
                ? zoom.createDouble(percent.get() / 100.0)
                : zoom; // not a number: leave it alone
    }
}
