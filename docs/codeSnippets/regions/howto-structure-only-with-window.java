@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    GsonOps ops = GsonOps.INSTANCE;
    return Rules.ifFieldExists(ops, "window",
            Rules.addFieldAt(ops, "window.maximized",
                    new Dynamic<>(ops, ops.createBoolean(false))));
}
