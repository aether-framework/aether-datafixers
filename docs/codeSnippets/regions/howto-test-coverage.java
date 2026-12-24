@Test
void everyChangeOfTheSettingsHasAFix() {
    FixCoverage coverage = MigrationAnalyzer.forBootstrap(migrations)
            .from(1)
            .to(2)
            .includeFieldLevel(true)
            .analyzeCoverage();

    assertThat(coverage.gapsForType(new TypeReference("settings"))).isEmpty();
}
