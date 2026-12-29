@Configuration
public class UserDataConfiguration {

    @Bean
    SettingsMigrations settingsMigrations() {
        return new SettingsMigrations();
    }

    @Bean
    ProfileMigrations profileMigrations() {
        return new ProfileMigrations();
    }

    @Bean
    AetherDataFixer settingsFixer(SettingsMigrations bootstrap,
                                  AetherDataFixersProperties properties,
                                  DataFixerRegistry registry) {
        return createQualifiedFixer(
                bootstrap, "settings", properties, registry);
    }

    @Bean
    AetherDataFixer profileFixer(ProfileMigrations bootstrap,
                                 AetherDataFixersProperties properties,
                                 DataFixerRegistry registry) {
        return createQualifiedFixer(
                bootstrap, "profile", properties, registry);
    }
}
