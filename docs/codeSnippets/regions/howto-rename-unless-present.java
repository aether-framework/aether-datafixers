@Override
protected TypeRewriteRule makeRule(Schema input, Schema output) {
    GsonOps ops = GsonOps.INSTANCE;
    return Rules.seq(
            Rules.ifFieldMissing(ops, "theme",
                    Rules.renameField(ops, "colorScheme", "theme")),
            Rules.removeField(ops, "colorScheme"));
}
