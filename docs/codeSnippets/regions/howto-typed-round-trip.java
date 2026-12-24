@Test
void everyThemeKeepsItsStoredName() {
    Map<String, Theme> names = Map.of(
            "light", Theme.LIGHT,
            "dark", Theme.DARK);

    assertThat(names.values()).containsExactlyInAnyOrder(Theme.values());
    names.forEach((name, theme) -> {
        JsonPrimitive stored = new JsonPrimitive(name);
        assertThat(Theme.CODEC.parse(GsonOps.INSTANCE, stored).result())
                .contains(theme);
        assertThat(Theme.CODEC.encodeStart(GsonOps.INSTANCE, theme).result())
                .contains(stored);
    });
}
