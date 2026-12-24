static final Affine<Settings, Settings, String, String> AUTHOR = Affine.of(
        "author",
        settings -> Optional.ofNullable(settings.author()),
        (settings, author) -> new Settings(
                settings.window(), author,
                settings.theme(), settings.recent()));

static Settings trimAuthor(Settings settings) {
    return AUTHOR.modify(settings, String::strip);
}
