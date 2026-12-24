@Override public Object emptyMap() { return Map.of(); }

@Override
public Object createMap(Stream<Pair<Object, Object>> entries) {
    Map<String, Object> map = new LinkedHashMap<>();
    entries.forEach(e -> map.put(String.valueOf(e.first()), e.second()));
    return map;
}

@Override
public DataResult<Stream<Pair<Object, Object>>> getMapEntries(Object input) {
    return cast(Map.class, input, "map")
            .map(map -> fields(map).entrySet().stream()
                    .map(entry -> Pair.of(entry.getKey(), entry.getValue())));
}

@Override
public DataResult<Object> mergeToMap(Object map, Object key, Object value) {
    return getStringValue(key)
            .flatMap(name -> mergeToMap(map, Map.of(name, value)));
}

@Override
public DataResult<Object> mergeToMap(Object map, Object other) {
    return getMapEntries(map == EMPTY ? emptyMap() : map)
            .flatMap(first -> getMapEntries(other == EMPTY ? emptyMap() : other)
                    .map(second -> createMap(Stream.concat(first, second))));
}
