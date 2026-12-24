@ParameterizedTest
@ValueSource(strings = {"ON", "yes", "true", ""})
void keepsAnUnknownAutoSaveValue(String value) {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("autoSave", value)
            .put("width", 1280)
            .put("height", 800)
            .build();

    assertThat(migrate(old, 2)).hasStringField("autoSave", value);
}
