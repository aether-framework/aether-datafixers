static TaggedDynamic migrate(AetherDataFixer fixer, TaggedDynamic settings,
                             int storedVersion) {
    DiagnosticContext context = DiagnosticContext.create(
            DiagnosticOptions.builder().prettyPrintSnapshots(false).build());
    try {
        return fixer.update(settings, new DataVersion(storedVersion),
                fixer.currentVersion(), context);
    } catch (FixException e) {
        List<FixExecution> fixes = context.getReport().fixExecutions();
        FixExecution failed = fixes.get(fixes.size() - 1);
        System.out.println(failed.fixName() + " failed on "
                + failed.beforeSnapshot());
        throw e;
    }
}
