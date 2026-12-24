@Override
public Dynamic<T> apply(TypeReference type, Dynamic<T> settings,
                        DataFixerContext context) {
    Dynamic<T> zoom = settings.get("zoom");
    if (zoom == null) {
        return settings;
    }
    return settings.set("zoom", toFactor(zoom));
}

private static <T> Dynamic<T> toFactor(Dynamic<T> zoom) {
    String text = zoom.asString().result().orElse("");
    try {
        return zoom.createDouble(Integer.parseInt(text.strip()) / 100.0);
    } catch (NumberFormatException e) {
        return zoom; // not a number: leave it alone
    }
}
