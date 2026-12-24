public final class Editor {

    public static void main(String[] args) throws IOException {
        Path file = Path.of(args[0]);
        JsonElement old = JsonParser.parseString(Files.readString(file));

        AetherDataFixer fixer = new DataFixerRuntimeFactory()
                .create(SettingsMigrations.CURRENT, new SettingsMigrations());
        TaggedDynamic settings = new TaggedDynamic(
                SettingsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, old));
        TaggedDynamic current = fixer.update(
                settings, new DataVersion(1), SettingsMigrations.CURRENT);

        System.out.println(current.value().value());
    }
}
