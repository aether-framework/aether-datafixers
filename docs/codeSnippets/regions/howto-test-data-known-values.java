@ParameterizedTest
@CsvSource({"on, true", "off, false"})
void turnsAutoSaveIntoABoolean(String value, boolean expected) {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("autoSave", value)
            .put("width", 1280)
            .put("height", 800)
            .build();

    assertThat(migrate(old, 2)).hasBooleanField("autoSave", expected);
}
