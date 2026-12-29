public final class EditorSchemaV1 extends Schema {

    public EditorSchemaV1() {
        super(1, null);
    }

    @Override
    protected TypeRegistry createTypeRegistry() {
        return new SimpleTypeRegistry();
    }

    @Override
    protected void registerTypes() {
        registerType(new TypeReference("settings"), DSL.and(
                DSL.field("colorScheme", DSL.string()),
                DSL.field("fontSize", DSL.string()),
                DSL.field("autoSave", DSL.bool())));
    }
}
