public static final class Version1 extends EditorSchema {

    public Version1() {
        super(1, null);
    }

    @Override
    protected void registerTypes() {
        registerType(new TypeReference("settings"), DSL.remainder());
        registerType(new TypeReference("keymap"), DSL.remainder());
    }
}

public static final class Version2 extends EditorSchema {

    public Version2(Schema version1) {
        super(2, version1); // keeps "settings" and "keymap"
    }

    @Override
    protected void registerTypes() {
        registerType(new TypeReference("session"), DSL.remainder());
    }
}
