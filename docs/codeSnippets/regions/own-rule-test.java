@Test
void keepsAnEntryThatHasBothNames() {
    TypeRewriteRule rule = ListRules.renameInEntries(
            GsonOps.INSTANCE, "accounts", "mail", "email");
    JsonElement old = JsonParser.parseString(
            "{\"accounts\":[{\"mail\":\"old\",\"email\":\"new\"}]}");

    assertThat(run(rule, old)).isEqualTo(old);
}

private static Object run(TypeRewriteRule rule, JsonElement json) {
    Dynamic<?> data = new Dynamic<>(GsonOps.INSTANCE, json);
    Typed<?> result = rule.applyOrThrow(new Typed<>(Type.PASSTHROUGH, data));
    return ((Dynamic<?>) result.value()).value();
}
