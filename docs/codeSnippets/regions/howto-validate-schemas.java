@Test
void schemasAreComplete() {
    ValidationResult result = SchemaValidator.forBootstrap(
            new SettingsMigrations())
            .validateStructure()
            .validateConventions()
            .validate();

    assertThat(result.issues()).isEmpty();
}
