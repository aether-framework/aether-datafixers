@Override
protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
    Dynamic<JsonElement> on = new Dynamic<>(
            GsonOps.INSTANCE, new JsonPrimitive(true));
    return Rules.ifFieldEquals(GsonOps.INSTANCE, "autoSave", "on",
            Rules.setField(GsonOps.INSTANCE, "autoSave", on));
}
