public static <T> TypeRewriteRule requireText(
        DynamicOps<T> ops, String field) {
    return (type, input) -> {
        boolean isText = input.encode(ops).result()
                .map(data -> data.get(field))
                .filter(Dynamic::isString)
                .isPresent();
        return isText ? Optional.of(input) : Optional.empty();
    };
}
