public static Settings read(Dynamic<?> current) {
    return Settings.CODEC.parse(current)
            .getOrThrow(IllegalArgumentException::new);
}
