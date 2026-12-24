public enum Theme {
    LIGHT("light"), DARK("dark");

    public static final Codec<Theme> CODEC = Codecs.STRING.comapFlatMap(
            Theme::fromStored, theme -> theme.stored);

    private final String stored;

    Theme(String stored) {
        this.stored = stored;
    }

    private static DataResult<Theme> fromStored(String stored) {
        for (Theme theme : values()) {
            if (theme.stored.equals(stored)) {
                return DataResult.success(theme);
            }
        }
        return DataResult.error("Unknown theme: " + stored);
    }
}
