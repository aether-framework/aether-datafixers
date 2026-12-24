public final class UpdateWindowSize extends SchemaDataFix {

    public UpdateWindowSize(SchemaRegistry schemas) {
        super("update-window-size",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(
            Schema inputSchema, Schema outputSchema) {
        GsonOps ops = GsonOps.INSTANCE;
        return Rules.seq(
                Rules.renameField(ops, "w", "width"),
                Rules.renameField(ops, "h", "height"),
                Rules.groupFields(ops, "window", "width", "height"),
                Rules.removeField(ops, "telemetryId"));
    }
}
