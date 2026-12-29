public final class AutoSaveOffToBoolean extends SchemaDataFix {

    public AutoSaveOffToBoolean(SchemaRegistry schemas) {
        super("auto-save-off-to-boolean",
                new DataVersion(2), new DataVersion(3), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(
            Schema inputSchema, Schema outputSchema) {
        Dynamic<JsonElement> off = new Dynamic<>(
                GsonOps.INSTANCE, new JsonPrimitive(false));
        return Rules.ifFieldEquals(GsonOps.INSTANCE, "autoSave", "off",
                Rules.setField(GsonOps.INSTANCE, "autoSave", off));
    }
}
