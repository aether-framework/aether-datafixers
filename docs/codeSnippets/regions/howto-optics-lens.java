record Settings(String theme, Window window) {
}

record Window(int width, int height) {
}

static final Lens<Settings, Settings, Window, Window> WINDOW = Lens.of("window",
        Settings::window,
        (settings, window) -> new Settings(settings.theme(), window));

static final Lens<Window, Window, Integer, Integer> WIDTH = Lens.of("width",
        Window::width,
        (window, width) -> new Window(width, window.height()));

static Settings widen(Settings settings) {
    return WINDOW.compose(WIDTH).modify(settings, width -> width + 200);
}
