private static final Logger LOG = LoggerFactory.getLogger("editor.settings");

static TaggedDynamic migrate(AetherDataFixer fixer, TaggedDynamic settings,
                             DataVersion stored) {
    if (stored.equals(fixer.currentVersion())) {
        return settings;
    }
    DiagnosticContext context =
            DiagnosticContext.create(DiagnosticOptions.minimal());
    TaggedDynamic current = fixer.update(
            settings, stored, fixer.currentVersion(), context);

    MigrationReport report = context.getReport();
    List<String> fixes = report.fixExecutions().stream()
            .map(FixExecution::fixName).toList();
    LOG.info("Settings migrated from version {} to {} by {}",
            stored.getVersion(), report.toVersion().getVersion(), fixes);
    report.warnings().forEach(warning -> LOG.warn("Settings: {}", warning));
    return current;
}
