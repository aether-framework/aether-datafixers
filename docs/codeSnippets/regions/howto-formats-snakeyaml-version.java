public static String migrateFile(AetherDataFixer fixer, String text) {
    SnakeYamlOps ops = SnakeYamlOps.INSTANCE;
    Object old = SnakeYamlOps.wrap(yaml().load(text));
    if (!(ops.get(old, "version") instanceof Integer stored)) {
        throw new IllegalArgumentException("No version in the file");
    }

    DataVersion current = fixer.currentVersion();
    TaggedDynamic updated = fixer.update(
            new TaggedDynamic(new TypeReference("settings"),
                    new Dynamic<>(ops, old)),
            new DataVersion(stored), current);
    Object migrated = ops.set(updated.value().value(),
            "version", ops.createInt(current.getVersion()));
    return yaml().dump(SnakeYamlOps.unwrap(migrated));
}
