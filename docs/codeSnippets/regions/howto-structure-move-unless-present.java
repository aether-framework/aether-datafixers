@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    GsonOps ops = GsonOps.INSTANCE;
    return Rules.seq(
            Rules.conditionalTransform(ops,
                    settings -> hasNewSize(settings),
                    settings -> settings.remove("fontSize")),
            Rules.moveField(ops, "fontSize", "editor.font.size"));
}

private static boolean hasNewSize(Dynamic<JsonElement> settings) {
    return settings.getOptional("editor")
            .flatMap(editor -> editor.getOptional("font"))
            .flatMap(font -> font.getOptional("size"))
            .isPresent();
}
