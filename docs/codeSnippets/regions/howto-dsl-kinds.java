static TypeTemplate panel() {
    return DSL.taggedChoice("kind", Map.of(
            "terminal", DSL.field("shell", DSL.string()),
            "preview", DSL.field("live", DSL.bool())));
}
