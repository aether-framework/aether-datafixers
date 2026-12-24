public record Window(int width, int height) {

    public static final Codec<Window> CODEC = RecordCodecBuilder.create(
            window -> window.group(
                    Codecs.INT.fieldOf("width").forGetter(Window::width),
                    Codecs.INT.fieldOf("height").forGetter(Window::height)
            ).apply(window, Window::new));
}
