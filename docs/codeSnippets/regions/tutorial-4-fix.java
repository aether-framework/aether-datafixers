public final class SettingsV3ToV4 extends SchemaDataFix {

    public SettingsV3ToV4(SchemaRegistry schemas) {
        super("settings-v3-to-v4",
                new DataVersion(3), new DataVersion(4), schemas);
    }

    @Override
    protected TypeRewriteRule makeRule(Schema input, Schema output) {
        return Rules.transformField(GsonOps.INSTANCE, "recent",
                recent -> migrateAll(recent));
    }

    private static <T> Dynamic<T> migrateAll(Dynamic<T> recent) {
        return recent.asListStream()
                .map(entries -> recent.createList(
                        entries.map(SettingsV3ToV4::migrateEntry)))
                .result()
                .orElse(recent); // not a list: leave it alone
    }

    private static <T> Dynamic<T> migrateEntry(Dynamic<T> entry) {
        String kind = entry.getOptional("kind")
                .flatMap(value -> value.asString().result())
                .orElse("");
        return switch (kind) {
            case "file" -> rename(entry, "file", "path");
            case "project" -> rename(entry, "folder", "path");
            default -> entry; // an unknown kind stays as it is
        };
    }

    private static <T> Dynamic<T> rename(Dynamic<T> entry, String from,
            String to) {
        Dynamic<T> value = entry.get(from);
        return value == null ? entry : entry.remove(from).set(to, value);
    }
}
