public final class UpdateWindow extends SchemaDataFix {

    public UpdateWindow(SchemaRegistry schemas) {
        super("update-window", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.seq(
                Rules.renameFieldAt(GsonOps.INSTANCE, "window.size.w", "width"),
                Rules.transformFieldAt(GsonOps.INSTANCE, "window.title",
                        UpdateWindow::toUpperCase),
                Rules.removeFieldAt(GsonOps.INSTANCE, "window.handle"),
                Rules.addFieldAt(GsonOps.INSTANCE, "window.maximized",
                        new Dynamic<>(GsonOps.INSTANCE,
                                new JsonPrimitive(false))));
    }

    private static Dynamic<?> toUpperCase(Dynamic<?> title) {
        Optional<String> text = title.asString().result();
        return text.isPresent()
                ? title.createString(text.get().toUpperCase(Locale.ROOT))
                : title;
    }
}
