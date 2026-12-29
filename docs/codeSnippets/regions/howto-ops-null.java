/** Prepares the tree of a parser: Java null becomes empty(). */
public static Object wrap(Object tree) {
    return replace(tree, null, EMPTY);
}

/** Prepares a result for the writer: empty() becomes Java null. */
public static Object unwrap(Object tree) {
    return replace(tree, EMPTY, null);
}

private static Object replace(Object node, Object from, Object to) {
    if (node instanceof Map<?, ?> map) {
        Map<String, Object> copy = new LinkedHashMap<>();
        map.forEach((key, value) ->
                copy.put(String.valueOf(key), replace(value, from, to)));
        return copy;
    }
    if (node instanceof List<?> list) {
        return list.stream().map(entry -> replace(entry, from, to)).toList();
    }
    return node == from ? to : node;
}
