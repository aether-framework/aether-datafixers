@Test
void migratesPlainJavaData() {
    Map<String, Object> old = Map.of("colorScheme", "dark", "fontSize", 14);

    Dynamic<Object> settings = new Dynamic<>(JavaOps.INSTANCE, old);
    Dynamic<Object> current = DataFixTester.forFix(new RenameTheme<>())
            .withInput(settings)
            .forType("settings")
            .apply();

    assertThat(current.value())
            .isEqualTo(Map.of("theme", "dark", "fontSize", 14));
}
