static DataResult<Integer> fontSize(Dynamic<?> settings) {
    return settings.getOptional("fontSize")
            .map(value -> value.asInt())
            .orElseGet(() -> DataResult.error("fontSize is missing"))
            .flatMap(ReadFontSize::checkRange)
            .mapError(message -> "Settings: " + message);
}

private static DataResult<Integer> checkRange(int size) {
    return size >= 6 && size <= 72
            ? DataResult.success(size)
            : DataResult.error("fontSize " + size + " is not between 6 and 72");
}
