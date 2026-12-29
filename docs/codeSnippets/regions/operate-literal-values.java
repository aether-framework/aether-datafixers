@Override
protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
    // 14 was the fixed size in version 1. Not Settings.DEFAULT_FONT_SIZE:
    // that constant follows the application, not the old files.
    Dynamic<JsonElement> size = new Dynamic<>(
            GsonOps.INSTANCE, new JsonPrimitive(14));
    return Rules.addField(GsonOps.INSTANCE, "fontSize", size);
}
