@Override
public Dynamic<JsonElement> apply(TypeReference type, Dynamic<JsonElement> settings,
                                  DataFixerContext context) {
    Optional<String> theme = settings.getOptional("theme")
            .flatMap(value -> value.asString().result());
    if (theme.isPresent() && !List.of("dark", "light").contains(theme.get())) {
        context.warn("Unknown theme, kept as it is: {}", theme.get());
    }
    return settings;
}
