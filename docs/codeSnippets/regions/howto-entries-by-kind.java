public final class UpdatePanels extends SchemaDataFix {

    public UpdatePanels(SchemaRegistry schemas) {
        super("update-panels", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.transformField(GsonOps.INSTANCE, "panels",
                panels -> updateAll(panels));
    }

    private static <T> Dynamic<T> updateAll(Dynamic<T> panels) {
        return panels.asListStream()
                .map(entries -> panels.createList(
                        entries.map(UpdatePanels::updatePanel)))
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
}
