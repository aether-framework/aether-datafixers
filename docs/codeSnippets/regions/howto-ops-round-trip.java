@Test
void convertsToJsonAndBackWithoutLoss() {
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("author", null);
    data.put("fontSize", 14);
    data.put("zoom", 1.25);
    data.put("autoSave", true);
    data.put("window", Map.of("width", 1280));
    data.put("recent", Arrays.asList("notes.md", null, List.of(), Map.of()));

    JsonElement json = GsonOps.INSTANCE.convertTo(
            JavaOps.INSTANCE, JavaOps.wrap(data));
    Object back = JavaOps.INSTANCE.convertTo(GsonOps.INSTANCE, json);

    assertThat(JavaOps.unwrap(back)).isEqualTo(data);
}
