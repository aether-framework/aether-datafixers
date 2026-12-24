public record GroupedSettings(Look look, Saving saving) {

    public static final Codec<GroupedSettings> CODEC =
            RecordCodecBuilder.create(settings -> settings.group(
                    Look.CODEC.forGetter(GroupedSettings::look),
                    Saving.CODEC.forGetter(GroupedSettings::saving)
            ).apply(settings, GroupedSettings::new));

    public record Look(String theme, int fontSize) {
        static final MapCodec<Look> CODEC =
                RecordCodecBuilder.mapCodec(look -> look.group(
                        Codecs.STRING.fieldOf("theme")
                                .forGetter(Look::theme),
                        Codecs.INT.fieldOf("fontSize")
                                .forGetter(Look::fontSize)
                ).apply(look, Look::new));
    }

    public record Saving(boolean autoSave, int interval) {
        static final MapCodec<Saving> CODEC =
                RecordCodecBuilder.mapCodec(saving -> saving.group(
                        Codecs.BOOL.fieldOf("autoSave")
                                .forGetter(Saving::autoSave),
                        Codecs.INT.fieldOf("interval")
                                .forGetter(Saving::interval)
                ).apply(saving, Saving::new));
    }
}
