@Override
protected TypeRewriteRule makeRule(Schema inputSchema, Schema outputSchema) {
    return Rules.ifFieldMissing(GsonOps.INSTANCE, "layout",
            settings -> addLayout(settings));
}

private static <T> Dynamic<T> addLayout(Dynamic<T> settings) {
    Optional<Integer> width = number(settings, "width");
    Optional<Integer> height = number(settings, "height");
    if (width.isEmpty() || height.isEmpty()) {
        return settings;
    }
    String layout = width.get() > height.get() ? "wide" : "tall";
    return settings.set("layout", settings.createString(layout));
}

private static <T> Optional<Integer> number(Dynamic<T> settings, String field) {
    return settings.getOptional(field).flatMap(value -> value.asInt().result());
}
