public final class UpdateWindow extends SchemaDataFix {

    public UpdateWindow(SchemaRegistry schemas) {
        super("update-window", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        GsonOps ops = GsonOps.INSTANCE;
        return Rules.seq(
                Rules.renameFieldAt(ops, "window.size.w", "width"),
                Rules.transformFieldAt(ops, "window.title",
                        UpdateWindow::toUpperCase),
                Rules.removeFieldAt(ops, "window.handle"),
                Rules.addFieldAt(ops, "window.maximized",
                        new Dynamic<>(ops, ops.createBoolean(false))));
    }

    private static Dynamic<?> toUpperCase(Dynamic<?> title) {
        Optional<String> text = title.asString().result();
        return text.isPresent()
                ? title.createString(text.get().toUpperCase(Locale.ROOT))
                : title;
    }
}
