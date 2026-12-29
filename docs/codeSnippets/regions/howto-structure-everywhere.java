@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    GsonOps ops = GsonOps.INSTANCE;
    return Rules.everywhere(ops,
            Rules.renameField(ops, "colorScheme", "theme"));
}
