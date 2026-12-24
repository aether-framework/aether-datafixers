public final class RemoveTelemetryId extends SchemaDataFix {

    public RemoveTelemetryId(SchemaRegistry schemas) {
        super("remove-telemetry-id", new DataVersion(1), new DataVersion(2), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
        return Rules.removeField(GsonOps.INSTANCE, "telemetryId");
    }
}
