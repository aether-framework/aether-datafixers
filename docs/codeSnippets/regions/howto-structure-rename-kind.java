@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.transformField(GsonOps.INSTANCE, "panels",
            panels -> renameKinds(panels));
}

private static <T> Dynamic<T> renameKinds(Dynamic<T> panels) {
    return panels.asListStream()
            .map(entries -> panels.createList(
                    entries.map(RenamePanelKind::renameKind)))
            .result()
            .orElse(panels); // not a list: leave it alone
}

private static <T> Dynamic<T> renameKind(Dynamic<T> panel) {
    boolean isTerminal = panel.getOptional("kind")
            .flatMap(kind -> kind.asString().result())
            .filter("terminal"::equals)
            .isPresent();
    return isTerminal
            ? panel.set("kind", panel.createString("console"))
            : panel;
}
