public final class Editor {

    public static void main(String[] args) throws IOException {
        Path file = Path.of(args[0]);
        JsonObject settings = SettingsFile.load(file);
        SettingsFile.save(file, settings);

        String theme = settings.has("theme")
                ? settings.get("theme").getAsString() : "light";
        System.out.println("Theme: " + theme);
    }
}
