@Test
void renamesTheColorScheme() {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("colorScheme", "dark")
            .put("fontSize", 14)
            .build();
    Dynamic<JsonElement> expected = TestData.gson().object()
            .put("fontSize", 14)
            .put("theme", "dark")
            .build();

    DataFixTester.forFix(new RenameTheme<JsonElement>())
            .withInput(old)
            .forType("settings")
            .expectOutput(expected)
            .verify();
}
