static void printTypes(Schema schema) {
    String names = schema.types().references().stream()
            .map(TypeReference::getId)
            .sorted()
            .collect(Collectors.joining(", "));
    int version = schema.version().getVersion();
    System.out.println("Version " + version + ": " + names);
}
