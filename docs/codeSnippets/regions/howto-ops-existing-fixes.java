static Object migrateWithGsonFixes(
        AetherDataFixer fixer, Object tree, int from, int to) {
    JsonElement json = GsonOps.INSTANCE.convertTo(
            JavaOps.INSTANCE, JavaOps.wrap(tree));
    TaggedDynamic current = fixer.update(
            new TaggedDynamic(new TypeReference("settings"),
                    new Dynamic<>(GsonOps.INSTANCE, json)),
            new DataVersion(from), new DataVersion(to));
    return JavaOps.unwrap(
            current.value().convert(JavaOps.INSTANCE).value());
}
