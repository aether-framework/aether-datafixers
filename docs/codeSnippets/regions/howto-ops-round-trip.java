@Test
void convertsToJsonAndBackWithoutLoss() {
    JsonElement json = JsonParser.parseString(
            DocsFiles.text("types/ops-data.json"));

    Object data = JavaOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);

    assertThat(GsonOps.INSTANCE.convertTo(JavaOps.INSTANCE, data))
            .isEqualTo(json);
}
