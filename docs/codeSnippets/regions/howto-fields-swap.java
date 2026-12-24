@Override
protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
    return Rules.batch(GsonOps.INSTANCE, settings -> settings
            .rename("textColor", "oldTextColor")
            .rename("backColor", "textColor")
            .rename("oldTextColor", "backColor"));
}
