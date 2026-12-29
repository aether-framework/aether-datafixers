@Override
protected void registerTypes() {
    registerType(new TypeReference("settings"), DSL.and(
            DSL.field("colorScheme", DSL.string()),
            DSL.field("fontSize", DSL.intType())));
}
