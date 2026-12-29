private static Dynamic<JsonElement> settings() {
    return TestData.gson().object()
            .put("fontSize", 14)
            .put("theme", new Dynamic<>(GsonOps.INSTANCE, JsonNull.INSTANCE))
            .putObject("window", window -> window
                    .put("width", 1280)
                    .put("height", 800))
            .putList("recent", recent -> recent
                    .addObject(entry -> entry
                            .put("kind", "file")
                            .put("file", "notes.md"))
                    .add("todo.md"))
            .build();
}
