@Override
protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
    JsonElement window = JsonParser.parseString("""
            { "width": 1280, "height": 800 }
            """);
    return Rules.addField(GsonOps.INSTANCE, "window",
            new Dynamic<>(GsonOps.INSTANCE, window));
}
