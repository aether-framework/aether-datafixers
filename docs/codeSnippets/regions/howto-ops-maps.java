@Override
public Object emptyMap() {
    return Map.of();
}

@Override
public Object createMap(Stream<Pair<Object, Object>> entries) {
    Map<String, Object> map = new LinkedHashMap<>();
    entries.forEach(entry -> map.put(String.valueOf(entry.first()), entry.second()));
    return map;
}

@Override
public DataResult<Stream<Pair<Object, Object>>> getMapEntries(Object input) {
    return cast(Map.class, input, "map").map(map -> fields(map).entrySet().stream()
            .map(entry -> Pair.of(entry.getKey(), entry.getValue())));
}

@Override
public DataResult<Object> mergeToMap(Object map, Object key, Object value) {
    return cast(Map.class, map, "map").map(fields -> set(fields, String.valueOf(key), value));
}

@Override
public DataResult<Object> mergeToMap(Object map, Object other) {
    return getMapEntries(map).flatMap(first -> getMapEntries(other)
            .map(second -> createMap(Stream.concat(first, second))));
}
