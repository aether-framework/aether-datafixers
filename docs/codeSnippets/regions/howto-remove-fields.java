public final class RemoveTelemetryFields extends SchemaDataFix {

    public RemoveTelemetryFields(SchemaRegistry schemas) {
        super("remove-telemetry-fields",
                new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.removeFields(GsonOps.INSTANCE, "telemetryId",
                "telemetryUrl");
    }
}
