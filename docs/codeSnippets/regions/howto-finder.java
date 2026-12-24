public final class WidenWindow extends SchemaDataFix {

    private static final Finder<?> WIDTH =
            Finder.field("window").then(Finder.field("width"));

    public WidenWindow(SchemaRegistry schemas) {
        super("widen-window", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.updateAt("widen window", GsonOps.INSTANCE, WIDTH,
                WidenWindow::widen);
    }

    private static Dynamic<?> widen(Dynamic<?> width) {
        Optional<Double> pixels = width.asDouble().result();
        return pixels.isPresent() && pixels.get() < 800
                ? width.createInt(800)
                : width;
    }
}
