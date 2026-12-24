record Settings(
        Window window,        // always there
        String author,        // null if the user gave no name
        Theme theme,          // one of two kinds
        List<String> recent)  // any number of files
{
}

record Window(int width, int height) {
}

sealed interface Theme permits NamedTheme, FileTheme {
}

record NamedTheme(String name) implements Theme {
}

record FileTheme(String path) implements Theme {
}
