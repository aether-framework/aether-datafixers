@Component
public class ProfileMigrator {

    private final MigrationService migrations;

    public ProfileMigrator(MigrationService migrations) {
        this.migrations = migrations;
    }

    public MigrationResult migrate(JsonObject profile, int storedVersion) {
        TaggedDynamic old = new TaggedDynamic(ProfileMigrations.PROFILE,
                new Dynamic<>(GsonOps.INSTANCE, profile));
        return migrations.migrate(old)
                .usingDomain("profile")
                .from(storedVersion)
                .toLatest()
                .execute();
    }
}
