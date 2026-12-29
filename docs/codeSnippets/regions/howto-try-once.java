public final class SeqWithTryOnce extends SchemaDataFix {

    public SeqWithTryOnce(SchemaRegistry schemas) {
        super("seq-with-try-once",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        Type<?> profile = input.require(new TypeReference("profile"));
        return Rules.seq(
                Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme"),
                Rules.tryOnce(Rules.ifType(profile,
                        Rules.renameField(
                                GsonOps.INSTANCE, "nick", "displayName"))),
                Rules.removeField(GsonOps.INSTANCE, "telemetryId"));
    }
}
