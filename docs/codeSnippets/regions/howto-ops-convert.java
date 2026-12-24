    @Override
    public <U> Object convertTo(DynamicOps<U> ops, U input) {
        if (ops.isMap(input)) {
            return createMap(ops.getMapEntries(input).orElse(Stream.empty())
                    .map(entry -> Pair.of(
                            convertTo(ops, entry.first()), convertTo(ops, entry.second()))));
        }
        if (ops.isList(input)) {
            return createList(ops.getList(input).orElse(Stream.empty())
                    .map(value -> convertTo(ops, value)));
        }
        if (ops.isString(input)) {
            return ops.getStringValue(input).getOrThrow(IllegalArgumentException::new);
        }
        if (ops.isNumber(input)) {
            return ops.getNumberValue(input).getOrThrow(IllegalArgumentException::new);
        }
        return ops.isBoolean(input)
                ? ops.getBooleanValue(input).getOrThrow(IllegalArgumentException::new)
                : EMPTY; // null in the source format
    }
}
