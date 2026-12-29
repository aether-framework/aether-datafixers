public abstract static class EditorSchema extends Schema {

    protected EditorSchema(int version, Schema previous) {
        super(version, previous);
    }

    @Override
    protected TypeRegistry createTypeRegistry() {
        return new SimpleTypeRegistry();
    }
}
