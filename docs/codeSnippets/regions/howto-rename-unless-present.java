@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    GsonOps ops = GsonOps.INSTANCE;
    return Rules.seqAll(
            Rules.ifFieldMissing(ops, "theme",
                    Rules.renameField(ops, "colorScheme", "theme")),
            Rules.removeField(ops, "colorScheme"));
}
