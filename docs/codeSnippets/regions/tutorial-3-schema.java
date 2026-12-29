public final class SettingsSchema extends Schema {

    public SettingsSchema(int version, Schema parent) {
        super(version, parent);
    }

    @Override
    protected TypeRegistry createTypeRegistry() {
        return new SimpleTypeRegistry();
    }

    @Override
    protected void registerTypes() {
        registerType(SettingsMigrations.SETTINGS, DSL.remainder());
    }
}
