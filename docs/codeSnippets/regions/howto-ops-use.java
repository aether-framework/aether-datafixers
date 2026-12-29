@Test
void migratesPlainJavaData() {
    Map<String, Object> old = new HashMap<>();
    old.put("colorScheme", "dark");
    old.put("author", null);

    Dynamic<Object> settings =
            new Dynamic<>(JavaOps.INSTANCE, JavaOps.wrap(old));
    Dynamic<Object> current = DataFixTester.forFix(new RenameTheme<>())
            .withInput(settings)
            .forType("settings")
            .apply();

    Map<String, Object> expected = new HashMap<>();
    expected.put("theme", "dark");
    expected.put("author", null);
    assertThat(JavaOps.unwrap(current.value())).isEqualTo(expected);
}
