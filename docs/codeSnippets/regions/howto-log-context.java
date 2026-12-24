static TaggedDynamic migrate(AetherDataFixer fixer, TaggedDynamic settings) {
    DataFixerContext context = new Slf4jDataFixerContext("editor.settings");
    return fixer.update(
            settings, new DataVersion(1), new DataVersion(2), context);
}
