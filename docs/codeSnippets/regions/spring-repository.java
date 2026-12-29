public interface SettingsRepository {

    Optional<StoredSettings> find(String userId);

    void save(StoredSettings settings);
}
