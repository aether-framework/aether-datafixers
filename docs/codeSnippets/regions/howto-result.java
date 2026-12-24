public static void print(Dynamic<?> current) {
    DataResult<Settings> result = Settings.CODEC.parse(current);
    result.ifSuccess(settings ->
            System.out.println("Theme: " + settings.theme()));
    result.ifError(message -> System.out.println("Not readable: " + message));
}
