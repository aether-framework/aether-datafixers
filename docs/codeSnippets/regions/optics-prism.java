static final Prism<Theme, Theme, FileTheme, FileTheme> FILE = Prism.of(
        "file",
        theme -> theme instanceof FileTheme file
                ? Optional.of(file)
                : Optional.empty(),
        file -> file);

static Theme moveToThemes(Theme theme) {
    return FILE.modify(theme, file -> new FileTheme("themes/" + file.path()));
}
