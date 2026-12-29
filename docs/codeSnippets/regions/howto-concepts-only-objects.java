static <T> Dynamic<T> addMaximized(Dynamic<T> window) {
    if (!window.isMap() || window.has("maximized")) {
        return window; // no object, or the field is already there
    }
    return window.set("maximized", window.createBoolean(false));
}
