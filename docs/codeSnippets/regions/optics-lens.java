static final Lens<Settings, Settings, Window, Window> WINDOW = Lens.of(
        "window",
        Settings::window,
        (settings, window) -> new Settings(
                window, settings.author(),
                settings.theme(), settings.recent()));

static final Lens<Window, Window, Integer, Integer> WIDTH = Lens.of(
        "width",
        Window::width,
        (window, width) -> new Window(width, window.height()));

static final Lens<Settings, Settings, Integer, Integer> WINDOW_WIDTH =
        WINDOW.compose(WIDTH);
