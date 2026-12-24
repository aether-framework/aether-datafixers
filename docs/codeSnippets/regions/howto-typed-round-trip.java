@Test
void writesTheThemeAsItWasStored() {
    JsonElement stored = new JsonPrimitive("dark");

    Theme theme = Theme.CODEC.parse(GsonOps.INSTANCE, stored)
            .getOrThrow(AssertionError::new);

    assertThat(theme).isEqualTo(Theme.DARK);
    assertThat(Theme.CODEC.encodeStart(GsonOps.INSTANCE, theme).result())
            .contains(stored);
}
