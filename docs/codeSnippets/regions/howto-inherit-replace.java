public static final class Version3 extends EditorSchema {

    public Version3(Schema version2) {
        super(3, version2);
    }

    @Override
    protected void registerTypes() {
        registerType(new TypeReference("settings"), DSL.and(
                DSL.field("theme", DSL.string()),
                DSL.field("fontSize", DSL.intType())));
    }
}
