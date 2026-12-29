@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.dynamicTransform("change one panel",
            GsonOps.INSTANCE, panel -> updatePanel(panel));
}
