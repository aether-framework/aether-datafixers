public static void main(String[] args) {
    Codec<List<String>> recent = Codecs.STRING.listOf();

    JsonElement json = recent.encodeStart(GsonOps.INSTANCE,
            List.of("notes.md", "todo.md"))
            .getOrThrow(IllegalStateException::new);
    System.out.println("Written: " + json);

    List<String> files = recent.parse(GsonOps.INSTANCE, json)
            .getOrThrow(IllegalArgumentException::new);
    System.out.println("Read: " + files);

    DataResult<Integer> wrong = Codecs.INT.parse(GsonOps.INSTANCE,
            new JsonPrimitive("large"));
    System.out.println("Error: " + wrong.error().orElseThrow());
}
