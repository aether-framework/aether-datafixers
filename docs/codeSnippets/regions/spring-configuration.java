@Configuration
public class MigrationConfiguration {

    @Bean
    SettingsMigrations settingsMigrations() {
        return new SettingsMigrations();
    }
}
