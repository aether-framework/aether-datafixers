static final Lens<Settings, Settings, Theme, Theme> THEME = Lens.of(
        "theme",
        Settings::theme,
        (settings, theme) -> new Settings(
                settings.window(), settings.author(),
                theme, settings.recent()));

// The prism FILE as an affine, because a lens does not compose with a prism.
static final Affine<Theme, Theme, FileTheme, FileTheme> FILE_AFFINE =
        Affine.of(FILE.id(), FILE::getOption, FILE::set);

static final Affine<Settings, Settings, FileTheme, FileTheme> THEME_FILE =
        Affine.fromLens(THEME).compose(FILE_AFFINE);
