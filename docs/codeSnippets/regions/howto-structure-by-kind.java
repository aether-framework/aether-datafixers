@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.transformField(GsonOps.INSTANCE, "panels",
            panels -> updateAll(panels));
}

private static <T> Dynamic<T> updateAll(Dynamic<T> panels) {
    return panels.asListStream()
            .map(entries -> panels.createList(
                    entries.map(ChangePanelsByKind::updatePanel)))
            .result()
            .orElse(panels); // not a list: leave it alone
}

private static <T> Dynamic<T> updatePanel(Dynamic<T> panel) {
    String kind = panel.getOptional("kind")
            .flatMap(value -> value.asString().result())
            .orElse("");
    return switch (kind) {
        case "terminal" -> panel.remove("shellVersion");
        case "preview" -> panel.set("live", panel.createBoolean(true));
        default -> panel; // an unknown kind stays as it is
    };
}
