@Override
protected TypeRewriteRule makeRule(Schema input, Schema output) {
    return Rules.dynamicTransform("split contrast", GsonOps.INSTANCE,
            settings -> splitContrast(settings));
}

private static <T> Dynamic<T> splitContrast(Dynamic<T> settings) {
    Optional<String> theme = settings.getOptional("theme")
            .flatMap(value -> value.asString().result());
    if (theme.isEmpty() || !theme.get().endsWith("-contrast")) {
        return settings;
    }
    String name = theme.get().substring(
            0, theme.get().length() - "-contrast".length());
    return settings
            .set("theme", settings.createString(name))
            .set("highContrast", settings.createBoolean(true));
}
