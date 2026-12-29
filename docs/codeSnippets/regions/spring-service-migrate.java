    private JsonObject migrate(StoredSettings stored, JsonObject document) {
        TaggedDynamic old = new TaggedDynamic(SettingsMigrations.SETTINGS,
                new Dynamic<>(GsonOps.INSTANCE, document));
        MigrationResult result = migrations.migrate(old)
                .from(stored.dataVersion())
                .toLatest()
                .execute();
        if (result.isFailure()) {
            throw new IllegalStateException(
                    "Settings of user " + stored.userId()
                            + " stay at version " + stored.dataVersion(),
                    result.getError().orElse(null));
        }
        return (JsonObject) result.getData().value().value();
    }
}
