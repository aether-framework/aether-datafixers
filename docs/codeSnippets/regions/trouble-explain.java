static void explain(AetherDataFixer fixer, TaggedDynamic data,
                    int from, int to) {
    DiagnosticContext context = DiagnosticContext.create(
            DiagnosticOptions.builder().maxSnapshotLength(0).build());
    fixer.update(data, new DataVersion(from), new DataVersion(to), context);

    MigrationReport report = context.getReport();
    System.out.println(data.type().getId() + " from " + from + " to " + to
            + ": " + report.fixCount() + " fixes");
    for (FixExecution fix : report.fixExecutions()) {
        System.out.println("  " + fix.fixName() + ": " + effect(fix));
    }
}

private static String effect(FixExecution fix) {
    if (!fix.beforeSnapshot().equals(fix.afterSnapshot())) {
        return "changed the data";
    }
    return fix.matchedRuleCount() < fix.ruleCount()
            ? "its rule did not match"
            : "found nothing to change";
}
