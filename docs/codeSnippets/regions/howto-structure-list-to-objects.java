@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.transformField(GsonOps.INSTANCE, "recent",
            recent -> toObjects(recent));
}

private static <T> Dynamic<T> toObjects(Dynamic<T> recent) {
    return recent.asListStream()
            .map(entries -> recent.createList(
                    entries.map(RecentToObjects::toObject)))
            .result()
            .orElse(recent); // not a list: leave it alone
}

private static <T> Dynamic<T> toObject(Dynamic<T> entry) {
    return entry.asString().result().isPresent()
            ? entry.emptyMap().set("path", entry)
            : entry; // no text: leave it alone
}
