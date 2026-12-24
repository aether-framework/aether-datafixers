public final class UseOwnRule extends SchemaDataFix {

    public UseOwnRule(SchemaRegistry schemas) {
        super("use-own-rule", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return ListRules.renameInEntries(GsonOps.INSTANCE, "accounts", "mail",
                "email");
    }
}
