public static <T> TypeRewriteRule requireList(DynamicOps<T> ops, String field) {
    return (type, input) -> {
        boolean isList = input.encode(ops).result()
                .map(data -> data.get(field))
                .filter(Dynamic::isList)
                .isPresent();
        return isList ? Optional.of(input) : Optional.empty();
    };
}
