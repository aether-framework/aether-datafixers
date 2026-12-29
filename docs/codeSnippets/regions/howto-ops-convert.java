    @Override
    public <U> Object convertTo(DynamicOps<U> ops, U input) {
        if (ops.isMap(input)) {
            return createMap(ops.getMapEntries(input).orElse(Stream.empty())
                    .map(entry -> Pair.of(
                            convertTo(ops, entry.first()),
                            convertTo(ops, entry.second()))));
        }
        if (ops.isList(input)) {
            return createList(ops.getList(input).orElse(Stream.empty())
                    .map(value -> convertTo(ops, value)));
        }
        if (ops.isString(input)) {
            return ops.getStringValue(input).orElse(null);
        }
        if (ops.isNumber(input)) {
            return ops.getNumberValue(input).orElse(null);
        }
        if (ops.isBoolean(input)) {
            return ops.getBooleanValue(input).orElse(null);
        }
        if (ops.empty().equals(input)) {
            return EMPTY;
        }
        throw new IllegalArgumentException("Unsupported: " + input.getClass());
    }
}
