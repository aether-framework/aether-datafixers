public static JsonElement write(Settings settings) {
    return Settings.CODEC.encodeStart(GsonOps.INSTANCE, settings)
            .getOrThrow(IllegalStateException::new);
}
