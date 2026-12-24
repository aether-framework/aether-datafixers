@SpringBootTest
class UserDataMigrationTest {

    @Autowired
    private MigrationService migrations;

    @Autowired
    private ProfileMigrator profiles;

    @Test
    void migratesAnOldProfile() {
        assertThat(migrations.getAvailableDomains())
                .containsExactlyInAnyOrder("settings", "profile");
        assertThat(migrations.getCurrentVersion("settings").getVersion())
                .isEqualTo(2);
        assertThat(migrations.getCurrentVersion("profile").getVersion())
                .isEqualTo(5);

        JsonObject old = JsonParser.parseString("""
                {"name":"Ada","mail":"ada@example.com"}
                """).getAsJsonObject();
        MigrationResult result = profiles.migrate(old, 4);

        assertThat(result.getData().value().value())
                .hasToString("""
                        {"name":"Ada","email":"ada@example.com"}""");
    }
}
