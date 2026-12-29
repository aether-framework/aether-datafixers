@Override public boolean isString(Object v) { return v instanceof String; }
@Override public boolean isNumber(Object v) { return v instanceof Number; }
@Override public boolean isBoolean(Object v) { return v instanceof Boolean; }
@Override public boolean isList(Object v) { return v instanceof List; }
@Override public boolean isMap(Object v) { return v instanceof Map; }

@Override
public DataResult<String> getStringValue(Object input) {
    return cast(String.class, input, "string");
}

@Override
public DataResult<Number> getNumberValue(Object input) {
    return cast(Number.class, input, "number");
}

@Override
public DataResult<Boolean> getBooleanValue(Object input) {
    return cast(Boolean.class, input, "boolean");
}

private static <A> DataResult<A> cast(
        Class<A> type, Object input, String expected) {
    return type.isInstance(input)
            ? DataResult.success(type.cast(input))
            : DataResult.error("Not a " + expected + ": " + kind(input));
}
