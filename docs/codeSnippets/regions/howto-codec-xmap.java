public static final Codec<Duration> SAVE_INTERVAL =
        Codecs.LONG.xmap(Duration::ofSeconds, Duration::toSeconds);
