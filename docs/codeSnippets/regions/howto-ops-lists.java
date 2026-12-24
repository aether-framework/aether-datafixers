@Override
public Object emptyList() {
    return List.of();
}

@Override
public Object createList(Stream<Object> values) {
    return values.toList();
}

@Override
@SuppressWarnings("unchecked")
public DataResult<Stream<Object>> getList(Object input) {
    return cast(List.class, input, "list")
            .map(list -> ((List<Object>) list).stream());
}

@Override
public DataResult<Object> mergeToList(Object list, Object value) {
    return getList(list == EMPTY ? emptyList() : list)
            .map(values -> Stream.concat(values, Stream.of(value)).toList());
}
