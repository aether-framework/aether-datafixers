public final class RenameThemeRule extends SchemaDataFix {

    private final DynamicOps<?> ops;

    public RenameThemeRule(SchemaRegistry schemas, DynamicOps<?> ops) {
        super("rename-theme", new DataVersion(1), new DataVersion(2), schemas);
        this.ops = ops;
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.renameField(this.ops, "colorScheme", "theme");
    }
}
