public static void print(AetherDataFixer fixer, TaggedDynamic settings,
                         int storedVersion) {
    DiagnosticContext context = DiagnosticContext.create(
            DiagnosticOptions.builder().prettyPrintSnapshots(false).build());
    fixer.update(settings, new DataVersion(storedVersion),
            fixer.currentVersion(), context);

    MigrationReport report = context.getReport();
    System.out.println("Fixes for \"" + report.type().getId() + "\": "
            + report.fixCount());
    for (FixExecution fix : report.fixExecutions()) {
        System.out.println(fix.fixName());
        System.out.println("  before: " + fix.beforeSnapshot());
        System.out.println("  after:  " + fix.afterSnapshot());
    }
}
