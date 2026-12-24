static void printUnmatched(MigrationReport report) {
    for (FixExecution fix : report.fixExecutions()) {
        if (fix.matchedRuleCount() < fix.ruleCount()) {
            System.out.println(fix.fixName() + " did not match the data");
        }
    }
}
