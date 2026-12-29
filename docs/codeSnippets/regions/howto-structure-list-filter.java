@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.transformField(GsonOps.INSTANCE, "recent",
            recent -> dropUntitled(recent));
}

private static <T> Dynamic<T> dropUntitled(Dynamic<T> recent) {
    return recent.asListStream()
            .map(entries -> recent.createList(
                    entries.filter(entry -> !isUntitled(entry))))
            .result()
            .orElse(recent); // not a list: leave it alone
}

private static boolean isUntitled(Dynamic<?> entry) {
    return entry.asString().result()
            .filter("untitled"::equals)
            .isPresent();
}
