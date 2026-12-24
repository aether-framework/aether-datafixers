@Test
void everyChangeOfTheSettingsHasAFix() {
    FixCoverage coverage = MigrationAnalyzer.forBootstrap(migrations)
            .from(1)
            .to(EditorMigrations.CURRENT)
            .analyzeCoverage();

    assertThat(coverage.gapsForType(new TypeReference("settings"))).isEmpty();
}
