private static Dynamic<JsonElement> parse(String json) {
    return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(json));
}

@Test
void keepsAListThatIsNoList() {
    Dynamic<JsonElement> old = parse("""
            {
              "version": 3,
              "recent": "notes.md"
            }
            """);

    assertThat(migrate(old, 3)).isEqualTo(old);
}
