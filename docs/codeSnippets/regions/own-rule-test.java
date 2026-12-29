@Test
void addsTheHashToAColor() {
    assertThat(migrate("{'background':'1e1e1e'}"))
            .isEqualTo(json("{'background':'#1e1e1e'}"));
}

@Test
void keepsTheNameOfAColor() {
    assertThat(migrate("{'background':'black'}"))
            .isEqualTo(json("{'background':'black'}"));
}

private static Object migrate(String old) {
    GsonOps ops = GsonOps.INSTANCE;
    TypeRewriteRule rule = ColorRules.addHash(ops, "background");
    Dynamic<?> data = new Dynamic<>(ops, json(old));
    Typed<?> result = rule.applyOrThrow(new Typed<>(Type.PASSTHROUGH, data));
    return ((Dynamic<?>) result.value()).value();
}

private static JsonElement json(String text) {
    return JsonParser.parseString(text);
}
