public static <T> TypeRewriteRule renameInEntries(
        DynamicOps<T> ops, String list, String oldName, String newName) {
    return Rules.transformField(ops, list,
            value -> renameAll(value, oldName, newName));
}

private static <T> Dynamic<T> renameAll(
        Dynamic<T> list, String oldName, String newName) {
    return list.asListStream()
            .map(entries -> list.createList(
                    entries.map(entry -> rename(entry, oldName, newName))))
            .orElse(list); // not a list: keep it
}

private static <T> Dynamic<T> rename(
        Dynamic<T> entry, String oldName, String newName) {
    Dynamic<T> value = entry.get(oldName);
    if (value == null || entry.has(newName)) {
        return entry; // nothing to rename, or the new name is taken
    }
    return entry.remove(oldName).set(newName, value);
}
