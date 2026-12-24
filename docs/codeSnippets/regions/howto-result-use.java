static int fontSizeOrDefault(Dynamic<?> settings) {
    DataResult<Integer> size = fontSize(settings);
    size.ifError(System.out::println);
    return size.orElse(12);
}
