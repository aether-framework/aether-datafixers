MigrationResult result = migrations.migrate(old)
        .from(storedVersion)
        .toLatest()
        .withDiagnostics()
        .execute();
