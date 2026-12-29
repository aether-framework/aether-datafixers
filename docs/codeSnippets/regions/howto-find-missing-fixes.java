public static void print(DataFixerBootstrap migrations) {
    FixCoverage coverage = MigrationAnalyzer.forBootstrap(migrations)
            .from(1)
            .to(EditorMigrations.CURRENT)
            .analyzeCoverage();

    for (CoverageGap gap : coverage.gaps()) {
        System.out.println(gap.type().getId() + ", version "
                + gap.sourceVersion().getVersion() + " to "
                + gap.targetVersion().getVersion() + ": "
                + gap.reason().description());
    }
}
