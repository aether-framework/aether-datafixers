static TaggedDynamic migrate(AetherDataFixer fixer, TaggedDynamic settings,
                             DataVersion stored) {
    DataFixerContext context = new Slf4jDataFixerContext("editor.settings");
    return fixer.update(settings, stored, fixer.currentVersion(), context);
}
