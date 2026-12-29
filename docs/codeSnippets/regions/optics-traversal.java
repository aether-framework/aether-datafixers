static final Traversal<Settings, Settings, String, String> RECENT =
        Traversal.of("recent",
        settings -> settings.recent().stream(),
        (settings, change) -> new Settings(
                settings.window(), settings.author(), settings.theme(),
                settings.recent().stream().map(change).toList()));

static Settings useSlashes(Settings settings) {
    return RECENT.modify(settings, path -> path.replace('\\', '/'));
}
