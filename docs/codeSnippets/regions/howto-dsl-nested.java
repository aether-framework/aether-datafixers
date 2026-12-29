static TypeTemplate settings() {
    return DSL.and(
            DSL.field("theme", DSL.string()),
            DSL.field("window", window()),
            DSL.field("recent", DSL.list(DSL.string())));
}
