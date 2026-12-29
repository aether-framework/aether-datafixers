public record ThemedSettings(Theme theme, Duration saveInterval) {

    private static final Codec<Duration> SECONDS =
            Codecs.LONG.xmap(Duration::ofSeconds, Duration::toSeconds);

    public static final Codec<ThemedSettings> CODEC =
            RecordCodecBuilder.create(settings -> settings.group(
                    Theme.CODEC.fieldOf("theme")
                            .forGetter(ThemedSettings::theme),
                    SECONDS.fieldOf("saveInterval")
                            .forGetter(ThemedSettings::saveInterval)
            ).apply(settings, ThemedSettings::new));
}
