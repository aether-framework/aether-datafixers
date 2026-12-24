static Settings widen(Settings settings) {
    return WINDOW_WIDTH.modify(settings, width -> width + 200);
}

static Settings resetWidth(Settings settings) {
    return WINDOW_WIDTH.set(settings, 1280);
}
