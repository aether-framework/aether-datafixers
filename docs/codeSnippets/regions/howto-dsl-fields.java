static TypeTemplate window() {
    return DSL.and(
            DSL.field("width", DSL.intType()),
            DSL.field("height", DSL.intType()),
            DSL.optionalField("title", DSL.string()));
}
