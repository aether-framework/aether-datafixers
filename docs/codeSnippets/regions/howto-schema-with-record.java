public final class SettingsSchemaV2 extends Schema {

    public SettingsSchemaV2() {
        super(2, null);
    }

    @Override
    protected TypeRegistry createTypeRegistry() {
        return new SimpleTypeRegistry();
    }

    @Override
    protected void registerTypes() {
        registerType(new SimpleType<>(
                new TypeReference("settings"), Settings.CODEC));
    }
}
