@Override
protected TypeRewriteRule makeRule(Schema input, Schema output) {
    return Rules.batch(GsonOps.INSTANCE, settings -> settings
            .rename("textColor", "oldTextColor")
            .rename("backColor", "textColor")
            .rename("oldTextColor", "backColor"));
}
