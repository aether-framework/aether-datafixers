@Override
protected TypeRewriteRule makeRule(
        Schema inputSchema, Schema outputSchema) {
    return Rules.transformField(GsonOps.INSTANCE, "theme",
            RenameThemes::rename);
}

private static Dynamic<?> rename(Dynamic<?> theme) {
    return switch (theme.asString().result().orElse("")) {
        case "classic" -> theme.createString("light");
        case "light" -> theme.createString("bright");
        default -> theme; // any other value stays as it is
    };
}
