@Test
void keepsAFileWithoutALineNumber() {
    DataFixTester.forFix(new MergeRecentFiles<JsonElement>())
            .withInput(json("{'recent':['a.txt','b.txt'],'lines':[12]}"))
            .forType("settings")
            .expectOutput(json("""
                    {'recent':[{'path':'a.txt','line':12},{'path':'b.txt'}]}
                    """))
            .verify();
}

private static Dynamic<JsonElement> json(String text) {
    return new Dynamic<>(GsonOps.INSTANCE, JsonParser.parseString(text));
}
