public static <T> TypeRewriteRule addHash(
        DynamicOps<T> ops, String field) {
    return Rules.transformField(ops, field, ColorRules::withHash);
}

private static <T> Dynamic<T> withHash(Dynamic<T> color) {
    return color.asString().result()
            .filter(text -> text.matches("[0-9a-fA-F]{6}"))
            .map(text -> color.createString("#" + text))
            .orElse(color); // no color in the old form: keep it
}
