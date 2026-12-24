public final class SettingsV2ToV3 extends SchemaDataFix {

    public SettingsV2ToV3(SchemaRegistry schemas) {
        super("settings-v2-to-v3",
                new DataVersion(2), new DataVersion(3), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.seq(
                Rules.groupFields(
                        GsonOps.INSTANCE, "window", "width", "height"),
                Rules.transformField(GsonOps.INSTANCE, "autoSave",
                        SettingsV2ToV3::toBoolean));
    }

    private static Dynamic<?> toBoolean(Dynamic<?> autoSave) {
        String text = autoSave.asString().result().orElse("");
        return switch (text) {
            case "on" -> autoSave.createBoolean(true);
            case "off" -> autoSave.createBoolean(false);
            default -> autoSave; // an unexpected value stays as it is
        };
    }
}
