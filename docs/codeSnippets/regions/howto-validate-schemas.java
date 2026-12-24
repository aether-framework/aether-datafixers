@Test
void schemasAreComplete() {
    ValidationResult result = SchemaValidator.forBootstrap(
            new SettingsMigrations())
            .validateStructure()
            .validateConventions()
            .withConventions(ConventionRules.RELAXED)
            .validate();

    assertThat(result.issues()).isEmpty();
}
