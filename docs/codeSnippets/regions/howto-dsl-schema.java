public final class DescribedSchema extends Schema {

    public DescribedSchema() {
        super(2, null);
    }

    @Override
    protected TypeRegistry createTypeRegistry() {
        return new SimpleTypeRegistry();
    }

    @Override
    protected void registerTypes() {
        registerType(new TypeReference("settings"), settings());
        registerType(new TypeReference("keymap"), DSL.remainder());
    }
}
