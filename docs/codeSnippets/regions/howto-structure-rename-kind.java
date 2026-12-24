private static <T> Dynamic<T> updatePanel(Dynamic<T> panel) {
    String kind = panel.getOptional("kind")
            .flatMap(value -> value.asString().result())
            .orElse("");
    return switch (kind) {
        case "terminal" -> panel.set("kind",
                panel.createString("console"));
        default -> panel; // an unknown kind stays as it is
    };
}
