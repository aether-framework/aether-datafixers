public record Settings(String theme, int fontSize, Window window,
        String language) {

    public static final Codec<Settings> CODEC = RecordCodecBuilder.create(
            settings -> settings.group(
                    Codecs.STRING.fieldOf("theme").forGetter(Settings::theme),
                    Codecs.INT.fieldOf("fontSize")
                            .forGetter(Settings::fontSize),
                    Window.CODEC.fieldOf("window").forGetter(Settings::window),
                    Codecs.STRING.optionalFieldOf("language", "en")
                            .forGetter(Settings::language)
            ).apply(settings, Settings::new));

    public record Window(int width, int height) {

        public static final Codec<Window> CODEC = RecordCodecBuilder.create(
                window -> window.group(
                        Codecs.INT.fieldOf("width").forGetter(Window::width),
                        Codecs.INT.fieldOf("height").forGetter(Window::height)
                ).apply(window, Window::new));
    }
}
