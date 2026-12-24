@Override
protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
    return Rules.transformField(GsonOps.INSTANCE, "autoSave",
            AutoSaveToBoolean::toBoolean);
}

private static Dynamic<?> toBoolean(Dynamic<?> autoSave) {
    return switch (autoSave.asString().result().orElse("")) {
        case "on", "yes" -> autoSave.createBoolean(true);
        case "off", "no" -> autoSave.createBoolean(false);
        default -> autoSave; // an unexpected value stays as it is
    };
}
