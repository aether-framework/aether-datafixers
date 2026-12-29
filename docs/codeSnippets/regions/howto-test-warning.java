@Test
void warnsAboutAnUnknownTheme() {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("theme", "solarized")
            .build();
    RecordingContext context = new RecordingContext();

    DataFixTester.forFix(new CheckTheme())
            .withInput(old)
            .forType("settings")
            .withContext(context)
            .expectOutput(old)
            .verify();

    assertThat(context.hasWarn("Unknown theme")).isTrue();
}
