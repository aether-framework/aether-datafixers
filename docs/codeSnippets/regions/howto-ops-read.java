@Override public boolean isString(Object value) { return value instanceof String; }
@Override public boolean isNumber(Object value) { return value instanceof Number; }
@Override public boolean isBoolean(Object value) { return value instanceof Boolean; }
@Override public boolean isList(Object value) { return value instanceof List; }
@Override public boolean isMap(Object value) { return value instanceof Map; }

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

private static <A> DataResult<A> cast(Class<A> type, Object input, String expected) {
    return type.isInstance(input)
            ? DataResult.success(type.cast(input))
            : DataResult.error("Not a " + expected + ": " + input);
}
