static void printFixes(AetherDataFixer fixer, TaggedDynamic settings,
                       int from, int to) {
    DiagnosticContext context = DiagnosticContext.create();
    fixer.update(
            settings, new DataVersion(from), new DataVersion(to), context);

    System.out.println("from " + from + " to " + to + ":");
    for (FixExecution fix : context.getReport().fixExecutions()) {
        System.out.println("  " + fix.fixName());
    }
}
