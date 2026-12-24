public static <T> TypeRewriteRule renameInEntries(
        DynamicOps<T> ops, String list, String oldName, String newName) {
    return Rules.transformField(ops, list,
            value -> renameAll(value, oldName, newName));
}

private static <T> Dynamic<T> renameAll(Dynamic<T> list, String oldName,
        String newName) {
    return list.asListStream()
            .map(entries -> list.createList(
                    entries.map(entry -> rename(entry, oldName, newName))))
            .result()
            .orElse(list); // not a list: leave it alone
}

private static <T> Dynamic<T> rename(Dynamic<T> entry, String oldName,
        String newName) {
    Dynamic<T> value = entry.get(oldName);
    return value == null ? entry : entry.remove(oldName).set(newName, value);
}
