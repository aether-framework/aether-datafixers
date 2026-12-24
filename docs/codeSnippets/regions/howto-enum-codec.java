public enum Theme {
    LIGHT, DARK;

    public static final Codec<Theme> CODEC = Codecs.STRING.comapFlatMap(
            Theme::fromName, theme -> theme.name().toLowerCase(Locale.ROOT));

    private static DataResult<Theme> fromName(String name) {
        return switch (name) {
            case "light" -> DataResult.success(LIGHT);
            case "dark" -> DataResult.success(DARK);
            default -> DataResult.error("Unknown theme: " + name);
        };
    }
}
