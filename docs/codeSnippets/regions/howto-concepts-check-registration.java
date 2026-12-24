static void check(Path version1File) throws IOException {
    AetherDataFixer fixer = new DataFixerRuntimeFactory().create(
            SettingsMigrations.CURRENT, new SettingsMigrations());
    JsonElement json =
            JsonParser.parseString(Files.readString(version1File));
    TaggedDynamic settings = new TaggedDynamic(
            SettingsMigrations.SETTINGS,
            new Dynamic<>(GsonOps.INSTANCE, json));

    DiagnosticContext context = DiagnosticContext.create();
    TaggedDynamic current = fixer.update(settings,
            new DataVersion(1), fixer.currentVersion(), context);

    context.getReport().fixExecutions()
            .forEach(fix -> System.out.println(fix.fixName()));
    System.out.println(current.value().value());
}
