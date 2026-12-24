@Test
void keepsWhatItDoesNotKnow() {
    Dynamic<JsonElement> old = TestData.gson().object()
            .put("colorScheme", "dark")
            .putObject("window", window -> window.put("width", 1280))
            .putList("recent", recent -> recent.add("notes.md"))
            .build();

    Dynamic<JsonElement> current = DataFixTester.forFix(
            new RenameTheme<JsonElement>())
            .withInput(old)
            .forType("settings")
            .apply();

    assertThat(current)
            .hasOnlyFields("theme", "window", "recent")
            .hasStringField("theme", "dark");
    assertThat(current).field("window").hasIntField("width", 1280);
    assertThat(current).field("recent").hasSize(1)
            .containsStringValues("notes.md");
}
