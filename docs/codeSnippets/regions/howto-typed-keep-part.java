public record SettingsWithPlugins(
        String theme, Optional<Dynamic<?>> pluginData) {

    public static final Codec<SettingsWithPlugins> CODEC =
            RecordCodecBuilder.create(settings -> settings.group(
                    Codecs.STRING.fieldOf("theme")
                            .forGetter(SettingsWithPlugins::theme),
                    Type.PASSTHROUGH.codec().optionalFieldOf("pluginData")
                            .forGetter(SettingsWithPlugins::pluginData)
            ).apply(settings, SettingsWithPlugins::new));
}
