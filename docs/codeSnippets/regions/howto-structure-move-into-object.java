@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    GsonOps ops = GsonOps.INSTANCE;
    return Rules.seq(
            Rules.moveField(ops, "width", "window.width"),
            Rules.moveField(ops, "height", "window.height"));
}
