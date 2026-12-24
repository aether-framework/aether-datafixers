static void print(AetherDataFixer fixer, TaggedDynamic settings,
                  DataVersion stored) {
    DiagnosticContext context =
            DiagnosticContext.create(DiagnosticOptions.minimal());
    fixer.update(settings, stored, fixer.currentVersion(), context);

    MigrationReport report = context.getReport();
    for (FixExecution fix : report.fixExecutions()) {
        System.out.println(fix.fixName() + ": "
                + fix.duration().toNanos() / 1_000 + " microseconds");
    }
}
