@Service
public class SettingsService {

    private final SettingsRepository repository;
    private final MigrationService migrations;

    public SettingsService(SettingsRepository repository,
                           MigrationService migrations) {
        this.repository = repository;
        this.migrations = migrations;
    }

    public JsonObject load(String userId) {
        StoredSettings stored = repository.find(userId).orElseThrow();
        JsonObject document =
                JsonParser.parseString(stored.document()).getAsJsonObject();
        int current = migrations.getCurrentVersion().getVersion();
        if (stored.dataVersion() == current) {
            return document;
        }

        JsonObject migrated = migrate(stored, document);
        repository.save(
                new StoredSettings(userId, current, migrated.toString()));
        return migrated;
    }
