public final class Editor {

    public static void main(String[] args) throws IOException {
        Path file = Path.of(args[0]);
        JsonObject settings = SettingsFile.load(file);
        SettingsFile.save(file, settings);
        System.out.println("Theme: " + settings.get("theme").getAsString());
    }
}
