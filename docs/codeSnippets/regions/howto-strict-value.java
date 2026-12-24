@Override
public Dynamic<JsonElement> apply(
        TypeReference type, Dynamic<JsonElement> settings,
        DataFixerContext context) {
    return settings.update("theme", theme -> {
        String name = theme.asString()
                .getOrThrow(IllegalArgumentException::new);
        return theme.createString(name.toLowerCase(Locale.ROOT));
    });
}
