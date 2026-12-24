static Settings widenByHand(Settings settings) {
    Window old = settings.window();
    return new Settings(
            new Window(old.width() + 200, old.height()),
            settings.author(), settings.theme(), settings.recent());
}
