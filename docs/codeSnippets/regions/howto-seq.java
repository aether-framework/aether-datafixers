public final class SeqStopsAtProfile extends SchemaDataFix {

    public SeqStopsAtProfile(SchemaRegistry schemas) {
        super("seq-stops-at-profile",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        Type<?> profile = input.require(new TypeReference("profile"));
        return Rules.seq(
                Rules.renameField(GsonOps.INSTANCE, "colorScheme", "theme"),
                Rules.ifType(profile,
                        Rules.renameField(
                                GsonOps.INSTANCE, "nick", "displayName")),
                Rules.removeField(GsonOps.INSTANCE, "telemetryId"));
    }
}
