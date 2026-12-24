static void printTypes(Schema schema) {
    String names = schema.types().references().stream()
            .map(TypeReference::getId)
            .sorted()
            .collect(Collectors.joining(", "));
    System.out.println("Version " + schema.version().getVersion() + ": " + names);
}
