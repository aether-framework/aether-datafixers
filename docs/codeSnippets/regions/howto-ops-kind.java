private static String kind(Object input) {
    return input == EMPTY ? "null"
            : input instanceof Map ? "map"
            : input instanceof List ? "list"
            : input instanceof String ? "string"
            : input instanceof Number ? "number"
            : input instanceof Boolean ? "boolean"
            : input.getClass().getSimpleName();
}
