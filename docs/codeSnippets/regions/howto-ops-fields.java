@Override public Object get(Object value, String key) {
    return fields(value).get(key);
}

@Override public boolean has(Object value, String key) {
    return fields(value).containsKey(key);
}

@Override
public Object set(Object value, String key, Object newValue) {
    Map<String, Object> copy = new LinkedHashMap<>(fields(value));
    copy.put(key, newValue);
    return copy;
}

@Override
public Object remove(Object value, String key) {
    if (!isMap(value)) {
        return value; // no fields: keep it
    }
    Map<String, Object> copy = new LinkedHashMap<>(fields(value));
    copy.remove(key);
    return copy;
}

@SuppressWarnings("unchecked")
private static Map<String, Object> fields(Object value) {
    return value instanceof Map ? (Map<String, Object>) value : Map.of();
}
