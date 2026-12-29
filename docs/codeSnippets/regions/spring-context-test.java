@SpringBootTest
class SettingsMigrationTest {

    @Autowired
    private MigrationService migrations;

    @Test
    void renamesTheColorScheme() {
        JsonObject old = JsonParser.parseString("""
                {"colorScheme":"dark","fontSize":14,"language":"en"}
                """).getAsJsonObject();

        MigrationResult result = migrations
                .migrate(new TaggedDynamic(SettingsMigrations.SETTINGS,
                        new Dynamic<>(GsonOps.INSTANCE, old)))
                .from(1)
                .toLatest()
                .execute();

        assertThat(result.getData().value().value())
                .hasToString("""
                        {"fontSize":14,"language":"en","theme":"dark"}""");
    }
}
