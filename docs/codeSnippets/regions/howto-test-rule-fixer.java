private static DataFixer fixer() {
    SettingsMigrations migrations = new SettingsMigrations();
    migrations.registerSchemas(new SimpleSchemaRegistry());

    DataFixerBuilder fixes = new DataFixerBuilder(SettingsMigrations.CURRENT);
    migrations.registerFixes(fixes);
    return fixes.build();
}
