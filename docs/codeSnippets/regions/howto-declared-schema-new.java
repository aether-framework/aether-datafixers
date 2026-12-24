public final class EditorSchemaV2 extends Schema {

    public EditorSchemaV2() {
        super(2, null);
    }

    @Override
    protected TypeRegistry createTypeRegistry() {
        return new SimpleTypeRegistry();
    }

    @Override
    protected void registerTypes() {
        registerType(new TypeReference("settings"), DSL.and(
                DSL.field("theme", DSL.string()),
                DSL.field("fontSize", DSL.intType()),
                DSL.field("autoSave", DSL.bool())));
        registerType(new TypeReference("keymap"), DSL.remainder());
    }
}
