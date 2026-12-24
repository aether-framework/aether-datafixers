static Dynamic<?> toBoolean(Dynamic<?> autoSave) {
    String text = autoSave.asString().result().orElse("");
    return switch (text) {
        case "on" -> autoSave.createBoolean(true);
        case "off" -> autoSave.createBoolean(false);
        default -> autoSave; // keep what the fix does not know
    };
}
