// Reads "Fira Code" as well as ["Fira Code", "monospace"]. Writes a list.
public static final Codec<List<String>> FONTS = Codecs.either(
        Codecs.STRING, Codecs.STRING.listOf()).xmap(
                fonts -> fonts.fold(List::of, list -> list), Either::right);
