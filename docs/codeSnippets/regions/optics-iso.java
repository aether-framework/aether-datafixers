static final Iso<FileTheme, FileTheme, String, String> PATH =
        Iso.of("path", FileTheme::path, FileTheme::new);

static final Getter<Window, Integer> AREA =
        Getter.of("area", window -> window.width() * window.height());
