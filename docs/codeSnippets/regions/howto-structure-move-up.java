@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.moveField(GsonOps.INSTANCE,
            "window.title", "title");
}
